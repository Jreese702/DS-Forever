// Triangles onto a canvas twice as fine as the picture, with depth.
#pragma once
#include "model.h"
#include "sheet.h"

namespace fig {
constexpr int kFine = 2;

struct Camera {  // looks along -X at a figure that faces +X; the turn moves the figure
    double cosT = 1, sinT = 0, dist = 1, focus = 1, mid = 0, offX = 0, offY = 0;
    double side = 0, up = 0;  // of the middle, in pixels (a close-up)
    int w = 0, h = 0;  // of the fine canvas
    Vec3 turned(const Vec3& v) const { return {cosT * v.x - sinT * v.y, sinT * v.x + cosT * v.y, v.z}; }
    Vec3 project(const Vec3& v) const {
        const Vec3 p = turned({v.x - offX, v.y - offY, v.z});
        const double d = dist - p.x;
        return {w / 2.0 + side + focus * p.y / d, h / 2.0 + up - focus * (p.z - mid) / d, d};
    }
};

struct Canvas {
    int w, h;
    std::vector<float> rgb, a, z;
    Canvas(int pw, int ph);
};

// a ceiling for all triangles of a picture together, so that broken numbers cannot keep a device busy
struct Work {
    double left = 0;
    int calls = 0;
    Stop stop;
    void spend(double pixels) {
        left -= pixels + 16;
        if (left < 0) throw Fail("too much to draw");
        if (stop.asked && (++calls & 255) == 0 && stop.asked(stop.arg)) throw Fail("stopped");
    }
};

struct Shape {  // one model in its place
    const Model* model = nullptr;
    std::vector<Vec3> p, screen;
    std::vector<float> n;  // turned to the camera
    bool flipped = false;  // mirrored: triangles run the other way round
};
struct Paint {
    Texture tex[3];
    int count = 0;
};
// how solid a batch is; false = nothing of it can be seen
bool visible(const Batch& b, float& opacity);
void drawBatch(Canvas& c, const Shape& s, const Batch& b, const Paint& paint, Work& work);
// marks what the triangles cover, both sides
void cover(std::vector<uint8_t>& mask, int w, int h, const std::vector<Vec3>& screen, const uint32_t* tri, size_t corners, Work& work);
extern const double kKey[3];  // where the light comes from
}  // namespace fig
