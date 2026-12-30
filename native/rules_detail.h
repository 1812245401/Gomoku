#pragma once
#include "forbiddenPoint/ForbiddenPointFinder.h"

// A replay query may include the stone being tested. Reconstruct the
// position before the move in native memory, without changing the Java board.
template <typename Stone>
inline void loadPosition(CForbiddenPointFinder& finder, const Stone* cells, int omitted = -1) {
    for (int p = 0; p < 225; ++p) {
        const auto stone = p == omitted ? 0 : cells[p];
        finder.SetStone(p%15, p/15, stone == 1 ? C_BLACK : stone == 2 ? C_WHITE : C_EMPTY);
    }
}

template <typename Stone>
inline bool forbiddenAt(const Stone* cells, int point) {
    CForbiddenPointFinder finder(15, false);
    loadPosition(finder, cells, point);
    return finder.isForbidden(point%15, point/15);
}

// Zero is legal. Keep the engine's bulk legality mask authoritative, including
// an exact five crossing an overline. Only classify locations known to be fouls.
inline void describeForbidden(CForbiddenPointFinder& finder, uint8_t* mask) {
    finder.fillForbiddenMap(mask);
    for (int p = 0; p < 225; p++) {
        if (!mask[p]) continue;
        if (finder.IsOverline(p%15, p/15)) mask[p] = 3;
        else if (finder.IsDoubleFour(p%15, p/15)) mask[p] = 2;
        else mask[p] = 1;
    }
}
