// The game's model (.m2), its .skin, and the pose of its bones.
#pragma once
#include "reader.h"

#include <functional>
#include <map>
#include <set>

namespace fig {
using FileOf = std::function<const Blob*(int32_t)>;  // a file the model names itself, null = not given

struct SubMesh {
    int id = 0;
    uint32_t start = 0, count = 0;  // into the skin's triangle corners
};
struct Batch {
    int prio = 0, layer = 0, ntex = 0;
    uint32_t shader = 0, sub = 0;
    int color = -1, look[3] = {-1, -1, -1};  // texture slot of the model
    int uv[3] = {0, 0, 0};
    uint32_t flags = 0, blend = 0;  // the material's
    float tint[3] = {1, 1, 1}, opacity = 1, weight[3] = {1, 1, 1};
};
struct Vertex {
    float p[3], n[3], uv[4];
    uint8_t w[4], b[4];
};
struct Bone {
    int key = -1, parent = -1;
    uint32_t crc = 0;
    Vec3 pivot;
};
constexpr int kNone = -1;

class Model {
public:
    // only the submeshes in 'shown' are kept (null = all)
    Model(Blob m2, Blob skin, const std::set<int>* shown, const FileOf& files);

    std::vector<SubMesh> subs;       // start / count now into tris
    std::vector<Batch> batches;      // of kept submeshes
    std::vector<uint32_t> tris;      // three corners each, into verts
    std::vector<Vertex> verts;       // only the used ones
    std::vector<std::pair<uint32_t, uint32_t>> textures;  // type, file id (0 = none)
    std::vector<Bone> bones;

    int sequence(int anim) const;  // kNone = the model has none
    int32_t missingAnim(int seq) const;  // the .anim file 'seq' needs and we do not have, 0 = none
    // hand: seq used for the bones under a closed hand (right, left)
    std::vector<Mat> pose(int seq, int handSeq = kNone, bool right = false, bool left = false) const;
    bool attachment(uint32_t id, int& bone, Vec3& at) const;
    std::vector<int32_t> missing;    // raw files the model names and we were not given

private:
    friend bool slimFile(Span file, std::vector<uint8_t>& out);
    Span md_, boneData_, seqData_, attData_, afid_;
    Table boneTab_, seqTab_, attTab_;
    FileOf files_;
    Span keys(int seq, int32_t* wanted) const;
    void head(Blob m2);
    void skin(Blob file, const std::set<int>* shown);
    Model() = default;
};

// the chunk of a file, empty when it has none
Span chunk(Span file, const char* tag);
void skinned(const Model& m, const std::vector<Mat>& pose, std::vector<Vec3>& p, std::vector<Vec3>& n);
void faceShape(const Model& m, Blob bone, std::vector<Mat>& pose);
// the first key of a track, false = it has none
bool firstKey(const Span& head, const Span& data, uint64_t track, int seq, void* out, size_t bytes);
}  // namespace fig
