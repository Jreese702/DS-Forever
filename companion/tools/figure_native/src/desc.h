// The description's lines (races/CONTRACT.md), checked and turned into numbers.
#pragma once
#include "reader.h"

#include <map>
#include <set>

namespace fig {
struct LayerLine {
    int tex, x, y, w, h, blend;
};
struct ModelLine {
    int m2 = -1, skin = -1;
    std::set<int> shown;
    bool all = true;
    std::map<int, int> tex;  // texture type -> blob
    int attach = 0;
    double scale = 1;
    bool mirror = false;
};
struct Desc {
    ModelLine body;
    int bone = -1;
    std::vector<ModelLine> seconds, parts;
    int canvasW = 0, canvasH = 0;
    std::vector<LayerLine> layers;
    std::map<int32_t, int> files;
    double turn = 0, margin = 5;
    double head = 0;  // 0 = the whole figure
};
Desc parse(const std::string& text, size_t blobs);
}  // namespace fig
