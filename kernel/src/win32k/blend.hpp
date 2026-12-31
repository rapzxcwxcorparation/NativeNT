// Rows of pixels with alpha on top of others: B8G8R8A8, colours multiplied by alpha.
// The row loops are in rust/src/blend.rs, which the kernel links in; the scalar helpers stay here for the
// per-pixel loops beside them and for the formulas the Rust code is tested against.
#pragma once

#include <algorithm>
#include "../nt.hpp"

namespace pn::win32k {

extern "C" {
void nativent_over_row(u32* d, const u32* s, i32 n, u32 solid);
void nativent_alpha_blend_row(u32* d, const u32* s, i32 n, u8 sca, bool per_pixel);
void nativent_transparent_blit_row(u32* d, const u32* s, i32 n, u32 key);
void nativent_mix_row(u32* d, const u32* s, i32 n, u8 alpha);
void nativent_swap_rb_row(u32* out, const u32* in, i32 n, u32 opaque);
void nativent_fill_rop_row(u32* d, i32 n, u32 pat, u32 code);
void nativent_blit_rop_row(u32* d, const u32* s, i32 n, u32 pat, u32 code);
void nativent_text_alpha_row(u32* row, const u8* a, i32 n, u32 pixel);
}

// Exact for 0 <= v <= 255 * 255: equals v / 255.
inline u8 div255_trunc(u32 v) { return static_cast<u8>((v + 1 + (v >> 8)) >> 8); }
// Exact for 0 <= v <= 255 * 255: equals (v + 127) / 255.
inline u8 div255_round(u32 v) {
    v += 128;
    return static_cast<u8>((v + (v >> 8)) >> 8);
}

inline u32 over_one(u32 s, u32 d) {
    u32 k = 256 - (s >> 24) - (s >> 31);
    return s + (((d & 0xFF00FF) * k >> 8 & 0xFF00FF) | ((d >> 8 & 0xFF00FF) * k & 0xFF00FF00));
}

// d = (s | solid) over d, for n pixels. The same to the bit as over_one for each.
// Only 0 and 0xFF000000 are used as solid; any other value is ignored, as it always was.
inline void over_row(u32* d, const u32* s, i32 n, u32 solid = 0) { nativent_over_row(d, s, n, solid); }

// Bit-exact GDI AlphaBlend row: p * sca / 255 + (q * (255 - a) + 127) / 255, clamped to 255.
inline void alpha_blend_row(u32* d, const u32* s, i32 n, u8 sca, bool per_pixel) {
    nativent_alpha_blend_row(d, s, n, sca, per_pixel);
}

// Copies every pixel from s to d whose low 24 bits do not match key.
inline void transparent_blit_row(u32* d, const u32* s, i32 n, u32 key) {
    nativent_transparent_blit_row(d, s, n, key);
}

// Constant-alpha blend matching host.cpp's mix(s, d, a) channel formula.
inline void mix_row(u32* d, const u32* s, i32 n, u8 alpha) { nativent_mix_row(d, s, n, alpha); }

// Swaps red and blue channels (safe in-place or out-of-place), optionally forcing opaque alpha (0xFF000000).
inline void swap_rb_row(u32* out, const u32* in, i32 n, u32 opaque) { nativent_swap_rb_row(out, in, n, opaque); }

// Branchless ternary raster operation (bit-exact across all 256 ROP3 codes).
inline u32 rop3_fast(u32 code, u32 p, u32 s, u32 d) {
    const u32 np = ~p, ns = ~s, nd = ~d;
    u32 r = 0;
    r |= (code & 0x01 ? ~0u : 0u) & (np & ns & nd);
    r |= (code & 0x02 ? ~0u : 0u) & (np & ns & d);
    r |= (code & 0x04 ? ~0u : 0u) & (np & s & nd);
    r |= (code & 0x08 ? ~0u : 0u) & (np & s & d);
    r |= (code & 0x10 ? ~0u : 0u) & (p & ns & nd);
    r |= (code & 0x20 ? ~0u : 0u) & (p & ns & d);
    r |= (code & 0x40 ? ~0u : 0u) & (p & s & nd);
    r |= (code & 0x80 ? ~0u : 0u) & (p & s & d);
    return r;
}

// Applies any ROP3 with source=0 (PatBlt/fill) to n destination pixels.
inline void fill_rop_row(u32* d, i32 n, u32 pat, u32 code) { nativent_fill_rop_row(d, n, pat, code); }

// Applies a ROP3 row blit from s to d (safe in-place or out-of-place).
inline void blit_rop_row(u32* d, const u32* s, i32 n, u32 pat, u32 code) { nativent_blit_rop_row(d, s, n, pat, code); }

// Bit-exact glyph alpha blend row: matches (src * al + dst * (255 - al)) / 255 with al >= 250 opaque.
inline void text_alpha_row(u32* row, const u8* a, i32 n, u32 pixel) { nativent_text_alpha_row(row, a, n, pixel); }

}  // namespace pn::win32k
