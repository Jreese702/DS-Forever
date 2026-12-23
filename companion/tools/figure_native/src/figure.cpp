#include "raster.h"

#include <algorithm>
#include <memory>

namespace fig {
namespace {
constexpr double kPi = 3.14159265358979323846;
constexpr int kMaxPicture = 2048, kStand = 0, kHandClosed = 15, kRightHand = 1, kLeftHand = 2, kFace = 32;

const Blob& pick(const std::vector<Blob>& blobs, int i) {
    require(i >= 0 && static_cast<size_t>(i) < blobs.size(), "a blob is missing");
    return blobs[static_cast<size_t>(i)];
}

struct Scene {
    Desc d;
    const std::vector<Blob>& blobs;
    std::string notes;
    Stop stop;

    explicit Scene(const std::string& text, const std::vector<Blob>& b, Stop s) : d(parse(text, b.size())), blobs(b), stop(s) {}

    void check() const {
        if (stop.asked && stop.asked(stop.arg)) throw Fail("stopped");
    }
    void note(const std::string& line) {
        if (notes.size() < 4000 && ("\n" + notes).find("\n" + line + "\n") == std::string::npos) notes += line + "\n";
    }
    FileOf files() const {
        return [this](int32_t id) -> const Blob* {
            const auto f = d.files.find(id);
            return f == d.files.end() ? nullptr : &blobs[static_cast<size_t>(f->second)];
        };
    }
    std::unique_ptr<Model> load(const ModelLine& l) const {
        return std::unique_ptr<Model>(new Model(pick(blobs, l.m2), pick(blobs, l.skin), l.all ? nullptr : &l.shown, files()));
    }
    // file id of a texture the model names itself, 0 = none
    static int32_t ownTexture(const Model& m, int slot) {
        if (slot < 0 || static_cast<size_t>(slot) >= m.textures.size()) return 0;
        const auto& t = m.textures[static_cast<size_t>(slot)];
        return t.first == 0 && t.second <= 0x7fffffffu ? static_cast<int32_t>(t.second) : 0;
    }
};

struct Placed {
    std::unique_ptr<Model> model;
    Shape shape;
    const std::map<int, int>* tex = nullptr;
    bool body = false;
};

void closedHands(const Desc& d, bool& right, bool& left) {
    right = left = false;
    for (const ModelLine& p : d.parts) right |= p.attach == kRightHand, left |= p.attach == kLeftHand;
}

void place(Placed& x, const Mat& where, bool mirror) {
    for (size_t i = 0; i < x.shape.p.size(); ++i) {
        x.shape.p[i] = where.at(x.shape.p[i]);
        Vec3 n = where.turn({x.shape.n[3 * i], x.shape.n[3 * i + 1], x.shape.n[3 * i + 2]});
        const double len = std::max(1e-9, std::sqrt(n.x * n.x + n.y * n.y + n.z * n.z));
        x.shape.n[3 * i] = static_cast<float>(n.x / len);
        x.shape.n[3 * i + 1] = static_cast<float>(n.y / len);
        x.shape.n[3 * i + 2] = static_cast<float>(n.z / len);
        require(finite(x.shape.p[i]) && std::fabs(x.shape.p[i].x) < 1e5 && std::fabs(x.shape.p[i].y) < 1e5 && std::fabs(x.shape.p[i].z) < 1e5,
                "a part's place makes no sense");
    }
    x.shape.flipped = mirror;
}

void stand(Placed& x, const std::vector<Mat>& pose) {
    std::vector<Vec3> n;
    skinned(*x.model, pose, x.shape.p, n);
    x.shape.model = x.model.get();
    x.shape.n.resize(n.size() * 3);
    for (size_t i = 0; i < n.size(); ++i) {
        x.shape.n[3 * i] = static_cast<float>(n[i].x);
        x.shape.n[3 * i + 1] = static_cast<float>(n[i].y);
        x.shape.n[3 * i + 2] = static_cast<float>(n[i].z);
    }
}

std::vector<Placed> build(Scene& s) {
    std::vector<Placed> all;
    const Desc& d = s.d;
    Placed body;
    body.model = s.load(d.body);
    body.tex = &d.body.tex;
    body.body = true;
    const Model& m = *body.model;
    require(m.missing.empty(), "a skeleton file is missing (needs() names it)");
    require(!m.verts.empty(), "the body has none of the asked geosets");
    const int seq = m.sequence(kStand);
    require(seq != kNone, "the body has no standing animation");
    bool right, left;
    closedHands(d, right, left);
    std::vector<Mat> pose = m.pose(seq, m.sequence(kHandClosed), right, left);
    if (d.bone >= 0) faceShape(m, pick(s.blobs, d.bone), pose);
    stand(body, pose);
    all.push_back(std::move(body));

    for (const ModelLine& l : d.parts) {
        s.check();
        int bone = 0;
        Vec3 at;
        if (!m.attachment(static_cast<uint32_t>(l.attach), bone, at)) {
            s.note("skipped part at " + std::to_string(l.attach) + ": the body has no such point");
            continue;
        }
        Placed x;
        x.model = s.load(l);
        x.tex = &l.tex;
        require(x.model->missing.empty(), "a skeleton file is missing (needs() names it)");
        if (x.model->verts.empty()) {
            s.note("skipped part at " + std::to_string(l.attach) + ": none of the asked geosets");
            continue;
        }
        stand(x, x.model->pose(x.model->sequence(kStand)));
        Mat hang;
        for (int i = 0; i < 3; ++i) hang.m[i][i] = l.scale * (l.mirror && i == 1 ? -1 : 1);
        hang.t[0] = at.x, hang.t[1] = at.y, hang.t[2] = at.z;
        place(x, pose[static_cast<size_t>(bone)] * hang, l.mirror);
        all.push_back(std::move(x));
    }

    std::map<uint32_t, size_t> byName;
    for (size_t i = 0; i < m.bones.size(); ++i) byName[m.bones[i].crc] = i;
    for (const ModelLine& l : d.seconds) {
        s.check();
        Placed x;
        x.model = s.load(l);
        x.tex = &d.body.tex;
        require(x.model->missing.empty(), "a skeleton file is missing (needs() names it)");
        if (x.model->verts.empty()) {
            s.note("skipped second: none of the asked geosets");
            continue;
        }
        std::vector<Mat> own(x.model->bones.size());
        for (size_t i = 0; i < own.size(); ++i) {
            const auto b = byName.find(x.model->bones[i].crc);
            if (b != byName.end()) own[i] = pose[b->second];
            else if (i) s.note("skipped second: a bone the body does not have");
        }
        stand(x, own);
        all.push_back(std::move(x));
    }
    return all;
}

void project(const Camera& cam, const std::vector<Vec3>& p, std::vector<Vec3>& out) {
    out.resize(p.size());
    for (size_t i = 0; i < p.size(); ++i) out[i] = cam.project(p[i]);
}

// fits the figure with all its gear into the picture, 'margin' of it free on every side
Camera frame(const std::vector<Placed>& all, int w, int h, double turn, double margin) {
    double lo = 1e18, hi = -1e18;
    for (const Placed& x : all)
        for (const Vec3& p : x.shape.p) lo = std::min(lo, p.z), hi = std::max(hi, p.z);
    require(hi - lo > 1e-4, "a figure without height");
    Camera c;
    const double tall = (hi - lo) * (1 + 2 * margin), half = std::tan(9 * kPi / 180);
    c.cosT = std::cos(turn * kPi / 180), c.sinT = std::sin(turn * kPi / 180);
    c.w = w * kFine, c.h = h * kFine;
    c.dist = tall / 2 / half;
    c.focus = c.h / 2.0 / half;
    c.mid = (lo + hi) / 2;
    double box[4];
    const auto measure = [&] {
        box[0] = box[2] = 1e18, box[1] = box[3] = -1e18;
        for (const Placed& x : all)
            for (const Vec3& p : x.shape.p) {
                const Vec3 q = c.project(p);
                require(q.z > 1e-3 && finite(q), "a figure too deep to frame");
                box[0] = std::min(box[0], q.x), box[1] = std::max(box[1], q.x);
                box[2] = std::min(box[2], q.y), box[3] = std::max(box[3], q.y);
            }
    };
    for (int i = 0; i < 4; ++i) {
        measure();
        c.focus /= std::max((box[1] - box[0]) / (c.w * (1 - 2 * margin)), (box[3] - box[2]) / (c.h * (1 - 2 * margin)));
        measure();
        c.mid -= ((box[2] + box[3]) / 2 - c.h / 2.0) * c.dist / c.focus;
        const double side = ((box[0] + box[1]) / 2 - c.w / 2.0) * c.dist / c.focus;
        c.offX += side * c.sinT, c.offY += side * c.cosT;
    }
    return c;
}

// comes closer until the picture is 'room' faces high; the place looked from stays, so nothing gets behind it
void closeUp(Camera& c, const Placed& body, double room) {
    Vec3 lo{1e18, 1e18, 1e18}, hi{-1e18, -1e18, -1e18};
    double feet = 1e18, top = -1e18;
    for (const Vec3& p : body.shape.p) feet = std::min(feet, p.z), top = std::max(top, p.z);
    bool any = false;
    for (const SubMesh& m : body.model->subs)
        if (m.id / 100 == kFace)
            for (size_t i = 0; i < m.count; ++i) {
                const Vec3& p = body.shape.p[body.model->tris[m.start + i]];
                lo = {std::min(lo.x, p.x), std::min(lo.y, p.y), std::min(lo.z, p.z)}, hi = {std::max(hi.x, p.x), std::max(hi.y, p.y), std::max(hi.z, p.z)};
                any = true;
            }
    require(any, "the body has no face to look at");
    const double size = std::max(std::max(hi.z - lo.z, hi.y - lo.y), (top - feet) * .02);
    const Vec3 at = c.project({(lo.x + hi.x) / 2, (lo.y + hi.y) / 2, (lo.z + hi.z) / 2 + .08 * size});
    c.side = c.w / 2.0 - at.x, c.up = c.h / 2.0 - at.y;
    const double near = std::min(c.w, c.h) / (room * size) / (c.focus / at.z);
    c.focus *= near, c.side *= near, c.up *= near;
}

struct Item {
    size_t which;
    const Batch* batch;
};
std::vector<Item> drawingOrder(const std::vector<Placed>& all) {
    std::vector<Item> r;
    for (size_t i = 0; i < all.size(); ++i)
        for (const Batch& b : all[i].model->batches) r.push_back({i, &b});
    std::stable_sort(r.begin(), r.end(), [](const Item& a, const Item& b) {
        const bool ga = a.batch->blend > 1, gb = b.batch->blend > 1;
        return ga != gb ? gb : a.batch->prio != b.batch->prio ? a.batch->prio < b.batch->prio : a.batch->layer < b.batch->layer;
    });
    return r;
}

// three box blurs with a broken radius: close to a bell curve, cheap at any size
void blur(std::vector<float>& a, int w, int h, double radius) {
    const double s = radius * radius / 3, l = std::floor((std::sqrt(12 * s + 1) - 1) / 2);
    const double r = l + (2 * l + 1) * (l * (l + 1) - 3 * s) / (6 * (s - (l + 1) * (l + 1)));
    const int whole = static_cast<int>(r);
    const float edge = static_cast<float>(r - whole), all = static_cast<float>(1 / (2 * r + 1));
    std::vector<float> line(static_cast<size_t>(std::max(w, h)));
    const auto run = [&](float* p, int n, int step) {
        for (int pass = 0; pass < 3; ++pass) {
            for (int i = 0; i < n; ++i) line[static_cast<size_t>(i)] = p[static_cast<ptrdiff_t>(i) * step];
            const auto at = [&](int i) { return line[static_cast<size_t>(std::min(std::max(i, 0), n - 1))]; };
            float sum = 0;
            for (int k = -whole; k <= whole; ++k) sum += at(k);
            for (int i = 0; i < n; ++i) {
                p[static_cast<ptrdiff_t>(i) * step] = (sum + edge * (at(i - whole - 1) + at(i + whole + 1))) * all;
                sum += at(i + whole + 1) - at(i - whole);
            }
        }
    };
    for (int y = 0; y < h; ++y) run(&a[static_cast<size_t>(y) * static_cast<size_t>(w)], w, 1);
    for (int x = 0; x < w; ++x) run(&a[static_cast<size_t>(x)], h, w);
}

// every drawn triangle dropped on the floor: once along the light, once straight down under the feet
std::vector<float> shadow(const std::vector<Placed>& all, const std::vector<Item>& items, const Camera& cam, int w, int h, Work& work) {
    double feet = 1e18, top = -1e18;
    for (const Vec3& p : all[0].shape.p) feet = std::min(feet, p.z), top = std::max(top, p.z);
    const double low = .13 * (top - feet);
    const Vec3 key{kKey[0], kKey[1], kKey[2]};
    const double lx = (cam.cosT * key.x + cam.sinT * key.y) / key.z, ly = (-cam.sinT * key.x + cam.cosT * key.y) / key.z;
    std::vector<float> sum(static_cast<size_t>(w) * static_cast<size_t>(h), 0);
    std::vector<uint8_t> mask;
    std::vector<float> soft(sum.size());
    for (int pass = 0; pass < 2; ++pass) {
        const bool under = pass == 1;
        const double lean = under ? 0 : .42;
        mask.assign(static_cast<size_t>(cam.w) * static_cast<size_t>(cam.h), 0);
        std::vector<std::vector<Vec3>> flat(all.size());
        for (const Item& it : items) {
            const Placed& x = all[it.which];
            if (it.batch->blend > 2 || it.batch->layer || (under && !x.body)) continue;
            std::vector<Vec3>& f = flat[it.which];
            if (f.empty()) {
                f.resize(x.shape.p.size());
                for (size_t i = 0; i < f.size(); ++i) {
                    const Vec3& p = x.shape.p[i];
                    const double up = std::max(p.z - feet, 0.0);
                    f[i] = cam.project({p.x - lx * up * lean, p.y - ly * up * lean, feet});
                    if (under && !(up < low)) f[i].z = -1;  // not a foot: its triangles are not drawn
                }
            }
            const SubMesh& m = x.model->subs[it.batch->sub];
            cover(mask, cam.w, cam.h, f, x.model->tris.data() + m.start, m.count, work);
        }
        for (int y = 0; y < h; ++y)
            for (int x = 0; x < w; ++x) {
                int n = 0;
                for (int j = 0; j < kFine; ++j)
                    for (int i = 0; i < kFine; ++i) n += mask[static_cast<size_t>(y * kFine + j) * static_cast<size_t>(cam.w) + static_cast<size_t>(x * kFine + i)];
                soft[static_cast<size_t>(y) * static_cast<size_t>(w) + static_cast<size_t>(x)] = static_cast<float>(n) / (kFine * kFine);
            }
        blur(soft, w, h, under ? h / 110.0 : h / 60.0);
        for (size_t i = 0; i < sum.size(); ++i) sum[i] = 1 - (1 - sum[i]) * (1 - soft[i] * .34f);
    }
    // gone before the picture's edge: no hard cut on a clear ground
    for (int x = 0; x < w; ++x) {
        const double e = std::min(std::min(x + .5, w - x - .5) / (w * .12), 1.0), k = e * std::sqrt(e);
        for (int y = 0; y < h; ++y) sum[static_cast<size_t>(y) * static_cast<size_t>(w) + static_cast<size_t>(x)] *= static_cast<float>(k);
    }
    return sum;
}

void paint(Scene& s, int w, int h, Picture& out) {
    require(w >= 16 && h >= 16 && w <= kMaxPicture && h <= kMaxPicture, "a picture of a silly size");
    std::vector<Placed> all = build(s);
    Camera cam = frame(all, w, h, s.d.turn, s.d.margin / 100);
    if (s.d.head > 0) closeUp(cam, all[0], s.d.head);
    for (Placed& x : all) {
        project(cam, x.shape.p, x.shape.screen);
        for (size_t i = 0; i + 2 < x.shape.n.size(); i += 3) {
            const Vec3 n = cam.turned({x.shape.n[i], x.shape.n[i + 1], x.shape.n[i + 2]});
            x.shape.n[i] = static_cast<float>(n.x), x.shape.n[i + 1] = static_cast<float>(n.y);
        }
    }
    const std::vector<Item> items = drawingOrder(all);
    Canvas cv(w, h);
    Work work;
    work.left = 40.0 * cv.w * cv.h;  // the trial's twenty figures all stay under 3
    work.stop = s.stop;
    {
        std::vector<uint8_t> body;
        if (s.d.canvasW) body = sheet(s.d, s.blobs, s.stop);
        for (const Item& it : items) {
            s.check();
            const Placed& x = all[it.which];
            // a lone triangle is a marker inside the body (the Skyborne's throat), not a piece anybody would miss
            float solid;
            const bool missed = visible(*it.batch, solid) && x.model->subs[it.batch->sub].count > 3;
            Paint p;
            p.count = it.batch->ntex;
            for (int k = 0; k < p.count; ++k) {
                const int slot = it.batch->look[k];
                const uint32_t type = slot >= 0 && static_cast<size_t>(slot) < x.model->textures.size() ? x.model->textures[static_cast<size_t>(slot)].first : 0xffff;
                const int32_t own = Scene::ownTexture(*x.model, slot);
                if (type == 1 && x.tex == &s.d.body.tex && s.d.canvasW) {
                    p.tex[k] = {body.data(), s.d.canvasW, s.d.canvasH};
                } else if (own) {
                    const auto f = s.d.files.find(own);
                    if (f != s.d.files.end()) p.tex[k] = texture(pick(s.blobs, f->second));
                } else {
                    const auto t = x.tex->find(static_cast<int>(std::min(type, 0xffffu)));
                    if (t != x.tex->end()) p.tex[k] = texture(pick(s.blobs, t->second));
                }
                if (!p.tex[k].px && missed)
                    s.note(std::string(k ? "plain" : "skipped") + " geoset " + std::to_string(x.model->subs[it.batch->sub].id) + (x.body ? " of the body" : " of a part") +
                           ": no texture " + (own ? "file " + std::to_string(own) : "type " + std::to_string(type)));
            }
            if (p.count && p.tex[0].px) drawBatch(cv, x.shape, *it.batch, p, work);
        }
    }
    s.check();
    const std::vector<float> dark = s.d.head > 0 ? std::vector<float>(static_cast<size_t>(w) * static_cast<size_t>(h), 0) : shadow(all, items, cam, w, h, work);
    out.w = w, out.h = h;
    out.argb.resize(static_cast<size_t>(w) * static_cast<size_t>(h));
    const float part = 1.f / (kFine * kFine);
    for (int y = 0; y < h; ++y)
        for (int x = 0; x < w; ++x) {
            float c[4] = {0, 0, 0, 0};
            for (int j = 0; j < kFine; ++j)
                for (int i = 0; i < kFine; ++i) {
                    const size_t id = static_cast<size_t>(y * kFine + j) * static_cast<size_t>(cv.w) + static_cast<size_t>(x * kFine + i);
                    for (size_t k = 0; k < 3; ++k) c[k] += cv.rgb[3 * id + k] * part;
                    c[3] += cv.a[id] * part;
                }
            const size_t at = static_cast<size_t>(y) * static_cast<size_t>(w) + static_cast<size_t>(x);
            float a = std::min(c[3], 1.f);
            a += (1 - a) * dark[at];
            uint32_t v = 0, most = 0;
            for (int k = 0; k < 3; ++k) {
                const float q = c[k] > 0 ? std::min(c[k], 1.f) : 0.f;
                const uint32_t b = static_cast<uint32_t>(q * 255 + .5f);
                most = std::max(most, b);
                v = v << 8 | b;
            }
            // a glow beside the figure has colour but no body: premultiplied colour may not be more than the alpha
            const uint32_t alpha = std::max(static_cast<uint32_t>(std::min(std::max(a, 0.f), 1.f) * 255 + .5f), most);
            out.argb[at] = alpha << 24 | v;
        }
    out.notes = s.notes;
}

template <class F>
bool guarded(std::string& error, F f) noexcept {
    try {
        error.clear();
        f();
        return true;
    } catch (const std::bad_alloc&) {
        error = "out of memory";  // short enough to need no memory of its own
    } catch (const std::exception& e) {
        try {
            error = e.what();
        } catch (...) {
            error = "out of memory";
        }
    } catch (...) {
        error = "unknown";
    }
    return false;
}
}  // namespace

bool draw(const std::string& desc, const std::vector<Blob>& blobs, int w, int h, Stop stop, Picture& out, std::string& error) noexcept {
    out.argb.clear();
    out.notes.clear();
    const bool ok = guarded(error, [&] {
        Scene s(desc, blobs, stop);
        paint(s, w, h, out);
    });
    if (!ok) out.argb.clear();
    return ok;
}

bool needs(const std::string& desc, const std::vector<Blob>& blobs, std::vector<int32_t>& out, std::string& error) noexcept {
    out.clear();
    return guarded(error, [&] {
        Scene s(desc, blobs, {});
        std::set<int32_t> want;
        const auto look = [&](const ModelLine& l, bool poses, bool hand) {
            const std::unique_ptr<Model> m = s.load(l);
            for (int32_t id : m->missing)
                if (id > 0) want.insert(id);
            if (poses && m->missing.empty())
                for (int anim : {kStand, kHandClosed}) {
                    const int seq = anim == kStand || hand ? m->sequence(anim) : kNone;
                    const int32_t id = seq == kNone ? 0 : m->missingAnim(seq);
                    if (id > 0) want.insert(id);
                }
            for (const Batch& b : m->batches)
                for (int k = 0; k < b.ntex; ++k)
                    if (const int32_t id = Scene::ownTexture(*m, b.look[k]); id && !s.d.files.count(id)) want.insert(-id);
        };
        bool right, left;
        closedHands(s.d, right, left);
        look(s.d.body, true, right || left);
        for (const ModelLine& l : s.d.parts) look(l, true, false);
        for (const ModelLine& l : s.d.seconds) look(l, false, false);
        out.assign(want.begin(), want.end());
    });
}
}  // namespace fig
