// The wakes' tables (lib/wakes.glsl) and the bad frame record (lib/bad_frame.glsl), words in one image (cg_data_img: 4096
// words a row, 580 rows). The file that both packs share counts its words as Vector lays them out, among its light
// tables; those aren't here, so the rows that are move up:
// - Vector's rows 1552..1871, the near wakes: rows 0..319;
// - its rows 1889..2145, the wide wakes, their foam and how long nothing has moved: rows 320..576;
// - the bad frame record: the last word of row 576;
// - after them the near lamps (lib/near_lamps.glsl), which only Daylite has: rows 577..579.

#if !defined LIB_DATA
#define LIB_DATA

layout(r32ui) uniform uimage2D cg_data_img;

const uint data_bad_frame = 2145u * 4096u + 4095u;
const uint data_near_lamps = 2146u * 4096u;

ivec2 data_texel(uint i) {
    int row = int(i >> 12u);
    return ivec2(int(i & 4095u), row < 1889 ? row - 1552 : row - 1889 + 320);
}

uint data_load(uint i) {
    return imageLoad(cg_data_img, data_texel(i)).r;
}

void data_store(uint i, uint v) {
    imageStore(cg_data_img, data_texel(i), uvec4(v));
}

uint data_or(uint i, uint v) {
    return imageAtomicOr(cg_data_img, data_texel(i), v);
}

#endif
