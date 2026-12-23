#include "model.h"

#include <algorithm>

namespace fig {
namespace {
constexpr uint32_t kMaxVerts = 1000000, kMaxBones = 4096, kMaxSeqs = 65535, kMaxTable = 65535, kMaxCorners = 3000000;
constexpr uint32_t kInline = 0x20, kAlias = 0x40;  // sequence flags: keys in this file / another sequence's keys

float clamp01(float v) { return v > 0 ? (v < 1 ? v : 1.f) : 0.f; }
}  // namespace

bool inverse(const Mat& a, Mat& out) {
    const auto& m = a.m;
    double c[3][3];
    for (int i = 0; i < 3; ++i)
        for (int j = 0; j < 3; ++j) {
            const int r0 = (j + 1) % 3, r1 = (j + 2) % 3, c0 = (i + 1) % 3, c1 = (i + 2) % 3;
            c[i][j] = m[r0][c0] * m[r1][c1] - m[r0][c1] * m[r1][c0];
        }
    const double det = m[0][0] * c[0][0] + m[0][1] * c[1][0] + m[0][2] * c[2][0];
    if (!(std::fabs(det) > 1e-18) || !std::isfinite(det)) return false;
    for (int i = 0; i < 3; ++i) {
        for (int j = 0; j < 3; ++j) out.m[i][j] = c[i][j] / det;
        out.t[i] = -(out.m[i][0] * a.t[0] + out.m[i][1] * a.t[1] + out.m[i][2] * a.t[2]);
    }
    return true;
}

Span chunk(Span f, const char* tag) {
    for (uint64_t at = 0; f.holds(at, 8);) {
        const uint32_t len = f.u32(at + 4);
        if (!f.holds(at + 8, len)) throw Fail("a chunk is cut short");
        if (std::memcmp(f.p + at, tag, 4) == 0) return Span(f.p + at + 8, len);
        at += 8ull + len;
    }
    return {};
}

bool firstKey(const Span& head, const Span& data, uint64_t track, int seq, void* out, size_t bytes) {
    if (!head.holds(track, 20)) return false;
    const bool global = static_cast<int16_t>(head.u16(track + 2)) >= 0;  // runs on its own clock, always in the main block
    const uint32_t lists = head.u32(track + 12), at = head.u32(track + 16);
    if (!lists) return false;
    uint32_t s = global || seq < 0 ? 0 : static_cast<uint32_t>(seq);
    if (s >= lists) s = 0;
    const uint64_t e = at + 8ull * s;
    if (!head.holds(e, 8) || !head.u32(e)) return false;
    const Span& src = global ? head : data;
    const uint32_t from = head.u32(e + 4);
    if (!src.holds(from, bytes)) return false;
    std::memcpy(out, src.p + from, bytes);
    return true;
}

void Model::head(Blob m2) {
    Span file(m2);
    require(file.p && file.n >= 8, "an empty model file");
    if (file.is("MD21")) {
        md_ = chunk(file, "MD21");
        afid_ = chunk(file, "AFID");
    } else {
        md_ = file;
    }
    require(md_.is("MD20"), "not a model file (or an encrypted one)");
    const uint32_t version = md_.u32(4);
    require(version >= 264 && version <= 280, "a model version this library does not know");
    boneData_ = seqData_ = attData_ = md_;
    const Span skid = file.is("MD21") ? chunk(file, "SKID") : Span();
    if (skid.n >= 4) {  // bones and animations live in a .skel
        const int32_t id = skid.get<int32_t>(0);
        const Blob* b = files_ ? files_(id) : nullptr;
        if (!b) {
            missing.push_back(id);
            return;
        }
        Span skel(*b);
        boneData_ = chunk(skel, "SKB1");
        seqData_ = chunk(skel, "SKS1");
        attData_ = chunk(skel, "SKA1");
        require(boneData_.n && seqData_.n, "a skeleton file without bones");
        const Span own = chunk(skel, "AFID");
        if (own.n) afid_ = own;
        boneTab_ = table(boneData_, 0, 88, kMaxBones, "bones");
        seqTab_ = table(seqData_, 8, 64, kMaxSeqs, "animations");
        if (attData_.n) attTab_ = table(attData_, 0, 40, kMaxTable, "attachment points");
    } else {
        boneTab_ = table(md_, 0x2c, 88, kMaxBones, "bones");
        seqTab_ = table(md_, 0x1c, 64, kMaxSeqs, "animations");
        attTab_ = table(md_, 0xf0, 40, kMaxTable, "attachment points");
    }
    bones.resize(boneTab_.n);
    for (uint32_t i = 0; i < boneTab_.n; ++i) {
        const uint64_t o = boneTab_.at + 88ull * i;
        Bone& b = bones[i];
        b.key = boneData_.get<int32_t>(o);
        b.parent = boneData_.get<int16_t>(o + 8);
        if (b.parent < 0 || b.parent >= static_cast<int>(i)) b.parent = -1;  // parents come first; anything else would be a loop
        b.crc = boneData_.u32(o + 12);
        b.pivot = {boneData_.get<float>(o + 76), boneData_.get<float>(o + 80), boneData_.get<float>(o + 84)};
        require(finite(b.pivot), "a bone's pivot is not a number");
    }
}

Model::Model(Blob m2, Blob skinFile, const std::set<int>* shown, const FileOf& files) : files_(files) {
    head(m2);
    const Table tex = table(md_, 0x50, 16, kMaxTable, "textures");
    const Span full(m2), txid = full.is("MD21") ? chunk(full, "TXID") : Span();
    for (uint32_t i = 0; i < tex.n; ++i)
        textures.emplace_back(md_.u32(tex.at + 16ull * i), txid.holds(4ull * i, 4) ? txid.u32(4ull * i) : 0u);
    skin(skinFile, shown);
}

void Model::skin(Blob file, const std::set<int>* shown) {
    const Span k(file);
    require(k.is("SKIN"), "not a skin file");
    const Table look = table(k, 4, 2, kMaxVerts, "skin vertices"), corner = table(k, 12, 2, kMaxCorners, "triangles");
    const Table sm = table(k, 28, 48, kMaxTable, "submeshes"), bt = table(k, 36, 24, kMaxTable, "batches");
    const Table vt = table(md_, 0x3c, 48, kMaxVerts, "vertices"), mats = table(md_, 0x70, 4, kMaxTable, "materials");
    const Table tl = table(md_, 0x80, 2, kMaxTable, "texture slots"), ul = table(md_, 0x88, 2, kMaxTable, "texture coordinates");
    const Table wl = table(md_, 0x90, 2, kMaxTable, "texture weights"), col = table(md_, 0x48, 40, kMaxTable, "colours");
    const Table wt = table(md_, 0x58, 20, kMaxTable, "opacities");

    std::vector<int> kept(sm.n, -1);
    std::vector<int32_t> vertexOf(vt.n, -1);
    uint64_t total = 0;
    for (uint32_t i = 0; i < sm.n; ++i) {
        const uint64_t o = sm.at + 48ull * i;
        SubMesh s;
        s.id = k.u16(o);
        if (shown && !shown->count(s.id)) continue;
        const uint64_t from = (k.u16(o + 8) + (static_cast<uint64_t>(k.u16(o + 2)) << 16)) / 3 * 3;
        const uint32_t count = k.u16(o + 10) / 3 * 3;
        require(from + count <= corner.n, "a submesh points outside its skin");
        total += count;
        require(total <= kMaxCorners, "too many triangles");
        s.start = static_cast<uint32_t>(tris.size());
        s.count = count;
        for (uint32_t c = 0; c < count; ++c) {
            const uint32_t slot = k.u16(corner.at + 2 * (from + c));
            require(slot < look.n, "a triangle points outside its skin");
            const uint32_t v = k.u16(look.at + 2ull * slot);
            require(v < vt.n, "a triangle points outside its model");
            if (vertexOf[v] < 0) {
                vertexOf[v] = static_cast<int32_t>(verts.size());
                const uint64_t a = vt.at + 48ull * v;
                Vertex x;
                std::memcpy(x.p, md_.p + a, 12);
                std::memcpy(x.w, md_.p + a + 12, 4);
                std::memcpy(x.b, md_.p + a + 16, 4);
                std::memcpy(x.n, md_.p + a + 20, 12);
                std::memcpy(x.uv, md_.p + a + 32, 16);
                verts.push_back(x);
            }
            tris.push_back(static_cast<uint32_t>(vertexOf[v]));
        }
        kept[i] = static_cast<int>(subs.size());
        subs.push_back(s);
    }

    const auto slot = [&](const Table& t, uint32_t at, int none) {
        return at < t.n ? static_cast<int>(static_cast<int16_t>(md_.u16(t.at + 2ull * at))) : none;
    };
    const auto opacity = [&](uint64_t track) {
        int16_t v = 32767;
        return firstKey(md_, md_, track, 0, &v, 2) ? clamp01(v / 32767.f) : 1.f;
    };
    for (uint32_t i = 0; i < bt.n; ++i) {
        const uint64_t o = bt.at + 24ull * i;
        const uint32_t s = k.u16(o + 4);
        require(s < sm.n, "a batch without a submesh");
        if (kept[s] < 0) continue;
        Batch b;
        b.sub = static_cast<uint32_t>(kept[s]);
        b.prio = k.get<int8_t>(o + 1);
        b.shader = k.u16(o + 2);
        b.color = k.get<int16_t>(o + 8);
        const uint32_t mat = k.u16(o + 10);
        require(mat < mats.n, "a batch without a material");
        b.flags = md_.u16(mats.at + 4ull * mat);
        b.blend = md_.u16(mats.at + 4ull * mat + 2);
        b.layer = k.u16(o + 12);
        b.ntex = std::min<int>(k.u16(o + 14), 3);
        for (int t = 0; t < 3; ++t) {
            const int w = slot(wl, k.u16(o + 20) + static_cast<uint32_t>(t), -1);
            b.look[t] = slot(tl, k.u16(o + 16) + static_cast<uint32_t>(t), 0);
            b.uv[t] = slot(ul, k.u16(o + 18) + static_cast<uint32_t>(t), 0);
            if (w >= 0 && w < static_cast<int>(wt.n)) b.weight[t] = opacity(wt.at + 20ull * static_cast<uint32_t>(w));
        }
        if (b.color >= 0 && b.color < static_cast<int>(col.n)) {
            const uint64_t c = col.at + 40ull * static_cast<uint32_t>(b.color);
            float rgb[3];
            if (firstKey(md_, md_, c, 0, rgb, 12))
                for (int t = 0; t < 3; ++t) b.tint[t] = std::isfinite(rgb[t]) ? std::min(std::max(rgb[t], 0.f), 16.f) : 1.f;
            b.opacity = opacity(c + 20);
        }
        batches.push_back(b);
    }
}

int Model::sequence(int anim) const {
    const auto at = [&](uint32_t i) { return seqTab_.at + 64ull * i; };
    for (uint32_t i = 0; i < seqTab_.n; ++i) {
        if (seqData_.u16(at(i)) != anim || seqData_.u16(at(i) + 2) != 0) continue;
        for (int hop = 0; hop < 64 && seqData_.u32(at(i) + 12) & kAlias; ++hop) {
            i = seqData_.u16(at(i) + 62);
            require(i < seqTab_.n, "an animation points outside its model");
        }
        return static_cast<int>(i);
    }
    return kNone;
}

// where the keys of a sequence live: the main block or its own .anim file; wanted = that file's id when it was not given
Span Model::keys(int seq, int32_t* wanted) const {
    if (seq < 0) return boneData_;
    const uint64_t o = seqTab_.at + 64ull * static_cast<uint32_t>(seq);
    if (seqData_.u32(o + 12) & kInline) return boneData_;
    for (uint64_t k = 0; afid_.holds(k, 8); k += 8) {
        const int32_t id = afid_.get<int32_t>(k + 4);
        if (afid_.u16(k) != seqData_.u16(o) || afid_.u16(k + 2) != seqData_.u16(o + 2) || !id) continue;
        const Blob* b = files_ ? files_(id) : nullptr;
        if (!b) {
            if (wanted) *wanted = id;
            return {};
        }
        const Span f(*b);
        if (!f.is("AFM2") && !f.is("AFSA") && !f.is("AFSB")) return f;
        const Span bone = chunk(f, "AFSB");
        return bone.n ? bone : chunk(f, "AFM2");
    }
    return boneData_;
}

int32_t Model::missingAnim(int seq) const {
    int32_t id = 0;
    keys(seq, &id);
    return id;
}

std::vector<Mat> Model::pose(int seq, int handSeq, bool right, bool left) const {
    std::vector<Mat> out(bones.size());
    if (seq == kNone) return out;
    require(!missingAnim(seq) && !(handSeq >= 0 && (right || left) && missingAnim(handSeq)), "an animation file is missing (needs() names it)");
    const Span stand = keys(seq, nullptr), hand = handSeq >= 0 ? keys(handSeq, nullptr) : Span();
    std::vector<int> finger(bones.size(), 0);  // 1 right, 2 left: this bone or one above it is a finger
    for (size_t i = 0; i < bones.size(); ++i) {
        const Bone& b = bones[i];
        finger[i] = b.key >= 8 && b.key < 13 ? 1 : b.key >= 13 && b.key < 18 ? 2 : b.parent >= 0 ? finger[static_cast<size_t>(b.parent)] : 0;
        const bool closed = handSeq >= 0 && ((finger[i] == 1 && right) || (finger[i] == 2 && left));
        const Span& data = closed ? hand : stand;
        const int s = closed ? handSeq : seq;
        const uint64_t o = boneTab_.at + 88ull * i;
        float t[3] = {0, 0, 0}, c[3] = {1, 1, 1};
        uint16_t q[4];
        firstKey(boneData_, data, o + 16, s, t, 12);
        firstKey(boneData_, data, o + 56, s, c, 12);
        for (int k = 0; k < 3; ++k) require(std::isfinite(t[k]) && std::isfinite(c[k]), "a bone's pose is not a number");
        Mat L;
        if (firstKey(boneData_, data, o + 36, s, q, 8)) {
            double x = q[0] / 32767.0 - 1, y = q[1] / 32767.0 - 1, z = q[2] / 32767.0 - 1, w = q[3] / 32767.0 - 1;
            const double len = std::sqrt(x * x + y * y + z * z + w * w);
            if (len > 0) x /= len, y /= len, z /= len, w /= len;
            const double r[3][3] = {{1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)},
                                    {2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)},
                                    {2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)}};
            std::memcpy(L.m, r, sizeof(r));
        }
        for (auto& row : L.m)
            for (int k = 0; k < 3; ++k) row[k] *= c[k];
        const Vec3 p = L.turn(b.pivot);
        L.t[0] = t[0] + b.pivot.x - p.x;
        L.t[1] = t[1] + b.pivot.y - p.y;
        L.t[2] = t[2] + b.pivot.z - p.z;
        out[i] = b.parent >= 0 ? out[static_cast<size_t>(b.parent)] * L : L;
    }
    return out;
}

bool Model::attachment(uint32_t id, int& bone, Vec3& at) const {
    for (uint32_t i = 0; i < attTab_.n; ++i) {
        const uint64_t o = attTab_.at + 40ull * i;
        if (attData_.u32(o) != id) continue;
        bone = attData_.u16(o + 4);
        at = {attData_.get<float>(o + 8), attData_.get<float>(o + 12), attData_.get<float>(o + 16)};
        return bone < static_cast<int>(bones.size()) && finite(at);
    }
    return false;
}

void skinned(const Model& m, const std::vector<Mat>& pose, std::vector<Vec3>& p, std::vector<Vec3>& n) {
    p.assign(m.verts.size(), {});
    n.assign(m.verts.size(), {});
    if (pose.empty()) throw Fail("a model without bones");
    for (size_t i = 0; i < m.verts.size(); ++i) {
        const Vertex& v = m.verts[i];
        const double sum = std::max(1e-6, (v.w[0] + v.w[1] + v.w[2] + v.w[3]) / 255.0);
        const Vec3 vp{v.p[0], v.p[1], v.p[2]}, vn{v.n[0], v.n[1], v.n[2]};
        for (int k = 0; k < 4; ++k) {
            if (!v.w[k]) continue;
            const double w = v.w[k] / 255.0 / sum;
            const Mat& b = pose[std::min<size_t>(v.b[k], pose.size() - 1)];
            const Vec3 a = b.at(vp), d = b.turn(vn);
            p[i].x += w * a.x, p[i].y += w * a.y, p[i].z += w * a.z;
            n[i].x += w * d.x, n[i].y += w * d.y, n[i].z += w * d.z;
        }
        const double len = std::max(1e-9, std::sqrt(n[i].x * n[i].x + n[i].y * n[i].y + n[i].z * n[i].z));
        n[i].x /= len, n[i].y /= len, n[i].z /= len;
        // far outside any figure: broken data, and it would wreck the framing
        require(finite(p[i]) && finite(n[i]) && std::fabs(p[i].x) < 1e4 && std::fabs(p[i].y) < 1e4 && std::fabs(p[i].z) < 1e4,
                "a model's shape makes no sense");
    }
}

// .bone: BIDA = bone numbers, BOMT = 4x4 row matrices, each around its bone's own pivot, on top of the pose
void faceShape(const Model& m, Blob file, std::vector<Mat>& pose) {
    const Span f(file);
    require(f.n > 4, "an empty face shape");
    const Span body = f.sub(4, f.n - 4), ids = chunk(body, "BIDA"), mats = chunk(body, "BOMT");
    const size_t n = ids.n / 2;
    require(n && mats.n / 64 >= n, "a face shape is cut short");
    std::vector<int> which(pose.size(), -1);
    for (size_t i = 0; i < n; ++i)
        if (const uint16_t b = ids.u16(2 * i); b < which.size()) which[b] = static_cast<int>(i);
    std::vector<Mat> out(pose.size());
    for (size_t b = 0; b < pose.size(); ++b) {
        const int parent = m.bones[b].parent;
        Mat inv;
        if (parent >= 0 && inverse(pose[static_cast<size_t>(parent)], inv)) out[b] = out[static_cast<size_t>(parent)] * (inv * pose[b]);
        else out[b] = pose[b];
        if (which[b] < 0) continue;
        float r[16];
        std::memcpy(r, mats.p + 64 * static_cast<size_t>(which[b]), 64);
        Mat q;
        for (int i = 0; i < 3; ++i)
            for (int j = 0; j < 3; ++j) {
                require(std::isfinite(r[4 * j + i]) && std::isfinite(r[12 + i]), "a face shape is not a number");
                q.m[i][j] = r[4 * j + i];
            }
        const Vec3 v = m.bones[b].pivot, w = q.turn(v);
        q.t[0] = r[12] + v.x - w.x;
        q.t[1] = r[13] + v.y - w.y;
        q.t[2] = r[14] + v.z - w.z;
        out[b] = out[b] * q;
    }
    pose.swap(out);
}

int32_t skinOf(Blob m2) noexcept {
    try {
        const Span f(m2), ids = f.is("MD21") ? chunk(f, "SFID") : Span();
        return ids.n >= 4 ? ids.get<int32_t>(0) : 0;
    } catch (...) {
        return 0;
    }
}

namespace {
struct Writer {
    std::vector<uint8_t> d;
    uint32_t add(const void* p, size_t n) {
        d.resize((d.size() + 15) / 16 * 16);
        const uint32_t at = static_cast<uint32_t>(d.size());
        d.insert(d.end(), static_cast<const uint8_t*>(p), static_cast<const uint8_t*>(p) + n);
        return at;
    }
    uint32_t room(size_t n) {
        const std::vector<uint8_t> z(n);
        return add(z.data(), n);
    }
    void u32(uint64_t at, uint32_t v) { std::memcpy(&d[at], &v, 4); }
    void u16(uint64_t at, uint16_t v) { std::memcpy(&d[at], &v, 2); }
};
void put(std::vector<uint8_t>& out, const char* tag, const void* p, size_t n) {
    const uint32_t len = static_cast<uint32_t>(n);
    out.insert(out.end(), tag, tag + 4);
    out.insert(out.end(), reinterpret_cast<const uint8_t*>(&len), reinterpret_cast<const uint8_t*>(&len) + 4);
    out.insert(out.end(), static_cast<const uint8_t*>(p), static_cast<const uint8_t*>(p) + n);
}
}  // namespace

bool slimFile(Span file, std::vector<uint8_t>& out) {
    if (!file.is("MD21") || chunk(file, "SKID").n) return false;  // with a .skel the model itself is already small
    Model m;
    m.head(Blob{file.p, file.n});
    const int seq[2] = {m.sequence(0), m.sequence(15)};
    const int anims[2] = {0, 15};
    const Span& md = m.md_;
    for (int s : seq)
        if (s >= 0 && !(md.u32(m.seqTab_.at + 64ull * static_cast<uint32_t>(s) + 12) & kInline)) return false;
    Writer w;
    w.room(0x138);
    std::memcpy(&w.d[0], md.p, 8);
    const auto copy = [&](uint32_t where, uint32_t each, uint32_t most, uint32_t keep, const char* what) {
        const Table t = table(md, where, each, most, what);
        const uint32_t n = std::min(t.n, keep), at = n ? w.add(md.p + t.at, static_cast<size_t>(n) * each) : 0;
        w.u32(where, n);
        w.u32(where + 4, at);
        return Table{n, at};
    };
    copy(0x3c, 48, kMaxVerts, 65536, "vertices");  // a skin's numbers are 16 bits wide: the rest cannot be reached
    copy(0x50, 16, kMaxTable, kMaxTable, "textures");
    copy(0x70, 4, kMaxTable, kMaxTable, "materials");
    copy(0x80, 2, kMaxTable, kMaxTable, "texture slots");
    copy(0x88, 2, kMaxTable, kMaxTable, "texture coordinates");
    copy(0x90, 2, kMaxTable, kMaxTable, "texture weights");
    copy(0xf0, 40, kMaxTable, kMaxTable, "attachment points");
    const Table bones = copy(0x2c, 88, kMaxBones, kMaxBones, "bones");
    const Table colors = copy(0x48, 40, kMaxTable, kMaxTable, "colours"), weights = copy(0x58, 20, kMaxTable, kMaxTable, "opacities");
    // a track keeps its first key per kept sequence
    const auto track = [&](uint64_t from, uint64_t to, const std::vector<int>& seqs, size_t bytes) {
        const uint32_t lists = w.room(8 * seqs.size());
        bool any = false;
        for (size_t i = 0; i < seqs.size(); ++i) {
            uint8_t key[12];
            if (!firstKey(md, md, from, seqs[i], key, bytes)) continue;
            const uint32_t at = w.add(key, bytes);
            w.u32(lists + 8 * i, 1);
            w.u32(lists + 8 * i + 4, at);
            any = true;
        }
        w.u16(to + 2, 0xffff);
        w.u32(to + 4, 0), w.u32(to + 8, 0);
        w.u32(to + 12, any ? static_cast<uint32_t>(seqs.size()) : 0);
        w.u32(to + 16, any ? lists : 0);
    };
    std::vector<int> kept;
    std::vector<uint8_t> list;
    for (int i = 0; i < 2; ++i) {
        if (seq[i] < 0) continue;
        kept.push_back(seq[i]);
        uint8_t s[64] = {};
        s[0] = static_cast<uint8_t>(anims[i]);
        s[12] = kInline;
        list.insert(list.end(), s, s + 64);
    }
    const uint32_t seqAt = list.empty() ? 0 : w.add(list.data(), list.size());
    w.u32(0x1c, static_cast<uint32_t>(kept.size()));
    w.u32(0x20, seqAt);
    const Table bone0 = table(md, 0x2c, 88, kMaxBones, "bones"), color0 = table(md, 0x48, 40, kMaxTable, "colours");
    const Table weight0 = table(md, 0x58, 20, kMaxTable, "opacities");
    const std::vector<int> still{0}, &poses = kept.empty() ? still : kept;
    for (uint32_t i = 0; i < bones.n; ++i)
        for (const auto& t : {std::pair<int, int>{16, 12}, {36, 8}, {56, 12}})
            track(bone0.at + 88ull * i + t.first, bones.at + 88ull * i + t.first, poses, static_cast<size_t>(t.second));
    for (uint32_t i = 0; i < colors.n; ++i) {
        track(color0.at + 40ull * i, colors.at + 40ull * i, still, 12);
        track(color0.at + 40ull * i + 20, colors.at + 40ull * i + 20, still, 2);
    }
    for (uint32_t i = 0; i < weights.n; ++i) track(weight0.at + 20ull * i, weights.at + 20ull * i, still, 2);
    out.clear();
    out.reserve(w.d.size() + 256);
    put(out, "MD21", w.d.data(), w.d.size());
    for (const char* tag : {"SFID", "TXID"})
        if (const Span c = chunk(file, tag); c.n) put(out, tag, c.p, c.n);
    return true;
}

bool slim(Blob m2, std::vector<uint8_t>& out, std::string& error) noexcept {
    try {
        error.clear();
        if (slimFile(Span(m2), out)) return true;
        error = "nothing to cut";
    } catch (const std::bad_alloc&) {
        error = "out of memory";
    } catch (const std::exception& e) {
        try { error = e.what(); } catch (...) {}
    } catch (...) {
    }
    out.clear();
    return false;
}
}  // namespace fig
