// Row compositing for the display pipeline: B8G8R8A8 pixels with colours multiplied by alpha.
// Bit-exact with the formulas in kernel/src/win32k/blend.hpp. On aarch64 the hot loops use NEON;
// the scalar loops are the definition and cover every other processor and the tail of each row.
#![allow(unsafe_op_in_unsafe_fn)]
#![cfg_attr(target_arch = "aarch64", allow(dead_code))]

#[cfg(target_arch = "aarch64")]
use core::arch::aarch64::*;

#[inline(always)]
fn div255_trunc(v: u32) -> u32 {
    (v + 1 + (v >> 8)) >> 8
}

#[inline(always)]
fn div255_round(v: u32) -> u32 {
    let v = v + 128;
    (v + (v >> 8)) >> 8
}

#[inline(always)]
fn over_one(s: u32, d: u32) -> u32 {
    let k = 256u32.wrapping_sub(s >> 24).wrapping_sub(s >> 31);
    let rb = ((d & 0x00FF_00FF).wrapping_mul(k) >> 8) & 0x00FF_00FF;
    let ag = ((d >> 8) & 0x00FF_00FF).wrapping_mul(k) & 0xFF00_FF00;
    s.wrapping_add(rb | ag)
}

#[inline(always)]
fn mix_two(u: u32, v: u32, a: u32, inv: u32) -> u32 {
    let w = u
        .wrapping_mul(a)
        .wrapping_add(v.wrapping_mul(inv))
        .wrapping_add(0x0080_0080);
    ((w.wrapping_add((w >> 8) & 0x00FF_00FF)) >> 8) & 0x00FF_00FF
}

#[inline(always)]
fn rop3_fast(code: u32, p: u32, s: u32, d: u32) -> u32 {
    let (np, ns, nd) = (!p, !s, !d);
    let m = |bit: u32| if code & bit != 0 { !0u32 } else { 0u32 };
    (m(0x01) & np & ns & nd)
        | (m(0x02) & np & ns & d)
        | (m(0x04) & np & s & nd)
        | (m(0x08) & np & s & d)
        | (m(0x10) & p & ns & nd)
        | (m(0x20) & p & ns & d)
        | (m(0x40) & p & s & nd)
        | (m(0x80) & p & s & d)
}

// ---- scalar definitions ----

unsafe fn over_row_scalar(d: *mut u32, s: *const u32, n: i32, solid: u32) {
    let mut x = 0;
    if solid == 0xFF00_0000 {
        while x < n {
            let i = x as isize;
            *d.offset(i) = *s.offset(i) | solid;
            x += 1;
        }
        return;
    }
    while x < n {
        let i = x as isize;
        *d.offset(i) = over_one(*s.offset(i), *d.offset(i));
        x += 1;
    }
}

unsafe fn alpha_blend_row_scalar(d: *mut u32, s: *const u32, n: i32, sca: u8, per_pixel: bool) {
    let mut x = 0;
    while x < n {
        let i = x as isize;
        let p = *s.offset(i);
        let q = *d.offset(i);
        let a = if per_pixel {
            div255_trunc((p >> 24) * sca as u32)
        } else {
            sca as u32
        };
        let inv = 255 - a;
        let mut out = 0u32;
        let mut sh = 0;
        while sh < 32 {
            let v = div255_trunc(((p >> sh) & 255) * sca as u32)
                + div255_round(((q >> sh) & 255) * inv);
            out |= v.min(255) << sh;
            sh += 8;
        }
        *d.offset(i) = out;
        x += 1;
    }
}

unsafe fn transparent_blit_row_scalar(d: *mut u32, s: *const u32, n: i32, key: u32) {
    let mut x = 0;
    while x < n {
        let i = x as isize;
        let p = *s.offset(i);
        if (p & 0x00FF_FFFF) != key {
            *d.offset(i) = p;
        }
        x += 1;
    }
}

unsafe fn mix_row_scalar(d: *mut u32, s: *const u32, n: i32, alpha: u8) {
    if n <= 0 {
        return;
    }
    let a = alpha as u32;
    let inv = 255 - a;
    let mut x = 0;
    while x < n {
        let i = x as isize;
        let p = *s.offset(i);
        let q = *d.offset(i);
        let rb = mix_two(p & 0x00FF_00FF, q & 0x00FF_00FF, a, inv);
        let g = mix_two((p >> 8) & 0xFF, (q >> 8) & 0xFF, a, inv) << 8;
        *d.offset(i) = rb | g;
        x += 1;
    }
}

unsafe fn swap_rb_row_scalar(out: *mut u32, input: *const u32, n: i32, opaque: u32) {
    let mut i = 0;
    while i < n {
        let k = i as isize;
        let p = *input.offset(k);
        *out.offset(k) = (p & 0xFF00_FF00) | ((p >> 16) & 0xFF) | ((p & 0xFF) << 16) | opaque;
        i += 1;
    }
}

unsafe fn fill_rop_row_scalar(d: *mut u32, n: i32, pat: u32, code: u32) {
    if n <= 0 {
        return;
    }
    let c00 = if code & 0x01 != 0 { !0u32 } else { 0 };
    let c01 = if code & 0x02 != 0 { !0u32 } else { 0 };
    let c10 = if code & 0x10 != 0 { !0u32 } else { 0 };
    let c11 = if code & 0x20 != 0 { !0u32 } else { 0 };
    let b = (pat & c10) | (!pat & c00);
    let a = ((pat & c11) | (!pat & c01)) ^ b;
    let mut x = 0;
    while x < n {
        let i = x as isize;
        *d.offset(i) = (*d.offset(i) & a) ^ b;
        x += 1;
    }
}

unsafe fn blit_rop_row_scalar(d: *mut u32, s: *const u32, n: i32, pat: u32, code: u32) {
    if n <= 0 {
        return;
    }
    match code {
        0x00 => core::ptr::write_bytes(d as *mut u8, 0, n as usize * 4),
        0xFF => core::ptr::write_bytes(d as *mut u8, 0xFF, n as usize * 4),
        0xCC => {
            if d as *const u32 != s {
                core::ptr::copy_nonoverlapping(s, d, n as usize);
            }
        }
        0xF0 => {
            let mut x = 0;
            while x < n {
                *d.offset(x as isize) = pat;
                x += 1;
            }
        }
        0x55 => {
            let mut x = 0;
            while x < n {
                let i = x as isize;
                *d.offset(i) = !*d.offset(i);
                x += 1;
            }
        }
        0x33 => {
            let mut x = 0;
            while x < n {
                let i = x as isize;
                *d.offset(i) = !*s.offset(i);
                x += 1;
            }
        }
        0xEE => {
            let mut x = 0;
            while x < n {
                let i = x as isize;
                *d.offset(i) |= *s.offset(i);
                x += 1;
            }
        }
        0x88 => {
            let mut x = 0;
            while x < n {
                let i = x as isize;
                *d.offset(i) &= *s.offset(i);
                x += 1;
            }
        }
        0x66 => {
            let mut x = 0;
            while x < n {
                let i = x as isize;
                *d.offset(i) ^= *s.offset(i);
                x += 1;
            }
        }
        0x44 => {
            let mut x = 0;
            while x < n {
                let i = x as isize;
                *d.offset(i) = *s.offset(i) & !*d.offset(i);
                x += 1;
            }
        }
        0xC0 => {
            let mut x = 0;
            while x < n {
                let i = x as isize;
                *d.offset(i) = pat & *s.offset(i);
                x += 1;
            }
        }
        0xBB => {
            let mut x = 0;
            while x < n {
                let i = x as isize;
                *d.offset(i) = !*s.offset(i) | *d.offset(i);
                x += 1;
            }
        }
        0x5A => fill_rop_row_scalar(d, n, pat, code),
        _ => {
            let mut x = 0;
            while x < n {
                let i = x as isize;
                *d.offset(i) = rop3_fast(code, pat, *s.offset(i), *d.offset(i));
                x += 1;
            }
        }
    }
}

unsafe fn text_alpha_row_scalar(row: *mut u32, a: *const u8, n: i32, pixel: u32) {
    if n <= 0 {
        return;
    }
    let sr = (pixel >> 16) & 0xFF;
    let sg = (pixel >> 8) & 0xFF;
    let sb = pixel & 0xFF;
    let mut xx = 0;
    while xx < n {
        let i = xx as isize;
        let al = *a.offset(i) as u32;
        if al == 0 {
            xx += 1;
            continue;
        }
        if al >= 250 {
            *row.offset(i) = pixel;
            xx += 1;
            continue;
        }
        let dst = *row.offset(i);
        let inv = 255 - al;
        let dr = div255_trunc(sr * al + ((dst >> 16) & 0xFF) * inv);
        let dg = div255_trunc(sg * al + ((dst >> 8) & 0xFF) * inv);
        let db = div255_trunc(sb * al + (dst & 0xFF) * inv);
        *row.offset(i) = (dr << 16) | (dg << 8) | db;
        xx += 1;
    }
}

// ---- NEON fast paths (aarch64) ----

#[cfg(target_arch = "aarch64")]
#[inline(always)]
unsafe fn over4_neon(
    d: *mut u32,
    off: isize,
    p: uint32x4_t,
    low: uint32x4_t,
    hi: uint32x4_t,
    v256: uint32x4_t,
) {
    let a = vshrq_n_u32::<24>(p);
    if vminvq_u32(a) == 255 {
        vst1q_u32(d.offset(off), p);
        return;
    }
    if vmaxvq_u32(p) == 0 {
        return;
    }
    let mut k = vsubq_u32(vsubq_u32(v256, a), vshrq_n_u32::<7>(a));
    k = vorrq_u32(k, vshlq_n_u32::<16>(k));
    let q = vld1q_u32(d.offset(off));
    let rb = vmulq_u16(
        vreinterpretq_u16_u32(vandq_u32(q, low)),
        vreinterpretq_u16_u32(k),
    );
    let ag = vmulq_u16(
        vreinterpretq_u16_u32(vandq_u32(vshrq_n_u32::<8>(q), low)),
        vreinterpretq_u16_u32(k),
    );
    let r = vorrq_u32(
        vreinterpretq_u32_u16(vshrq_n_u16::<8>(rb)),
        vandq_u32(vreinterpretq_u32_u16(ag), hi),
    );
    vst1q_u32(d.offset(off), vaddq_u32(p, r));
}

#[cfg(target_arch = "aarch64")]
unsafe fn over_row_neon(d: *mut u32, s: *const u32, n: i32, solid: u32) {
    let mut x: i32 = 0;
    if solid == 0xFF00_0000 {
        let v_solid = vdupq_n_u32(solid);
        while x + 16 <= n {
            let xi = x as isize;
            vst1q_u32(d.offset(xi), vorrq_u32(vld1q_u32(s.offset(xi)), v_solid));
            vst1q_u32(
                d.offset(xi + 4),
                vorrq_u32(vld1q_u32(s.offset(xi + 4)), v_solid),
            );
            vst1q_u32(
                d.offset(xi + 8),
                vorrq_u32(vld1q_u32(s.offset(xi + 8)), v_solid),
            );
            vst1q_u32(
                d.offset(xi + 12),
                vorrq_u32(vld1q_u32(s.offset(xi + 12)), v_solid),
            );
            x += 16;
        }
        while x + 4 <= n {
            let xi = x as isize;
            vst1q_u32(d.offset(xi), vorrq_u32(vld1q_u32(s.offset(xi)), v_solid));
            x += 4;
        }
        while x < n {
            let i = x as isize;
            *d.offset(i) = *s.offset(i) | solid;
            x += 1;
        }
        return;
    }
    let low = vdupq_n_u32(0x00FF_00FF);
    let hi = vdupq_n_u32(0xFF00_FF00);
    let v256 = vdupq_n_u32(256);
    while x + 16 <= n {
        let xi = x as isize;
        let p0 = vld1q_u32(s.offset(xi));
        let p1 = vld1q_u32(s.offset(xi + 4));
        let p2 = vld1q_u32(s.offset(xi + 8));
        let p3 = vld1q_u32(s.offset(xi + 12));
        let all_and = vandq_u32(vandq_u32(p0, p1), vandq_u32(p2, p3));
        if vminvq_u32(vshrq_n_u32::<24>(all_and)) == 255 {
            vst1q_u32(d.offset(xi), p0);
            vst1q_u32(d.offset(xi + 4), p1);
            vst1q_u32(d.offset(xi + 8), p2);
            vst1q_u32(d.offset(xi + 12), p3);
            x += 16;
            continue;
        }
        let all_or = vorrq_u32(vorrq_u32(p0, p1), vorrq_u32(p2, p3));
        if vmaxvq_u32(all_or) != 0 {
            over4_neon(d, xi, p0, low, hi, v256);
            over4_neon(d, xi + 4, p1, low, hi, v256);
            over4_neon(d, xi + 8, p2, low, hi, v256);
            over4_neon(d, xi + 12, p3, low, hi, v256);
        }
        x += 16;
    }
    while x + 4 <= n {
        let xi = x as isize;
        let p = vld1q_u32(s.offset(xi));
        let a = vshrq_n_u32::<24>(p);
        if vminvq_u32(a) == 255 {
            vst1q_u32(d.offset(xi), p);
        } else if vmaxvq_u32(p) != 0 {
            let mut k = vsubq_u32(vsubq_u32(v256, a), vshrq_n_u32::<7>(a));
            k = vorrq_u32(k, vshlq_n_u32::<16>(k));
            let q = vld1q_u32(d.offset(xi));
            let rb = vmulq_u16(
                vreinterpretq_u16_u32(vandq_u32(q, low)),
                vreinterpretq_u16_u32(k),
            );
            let ag = vmulq_u16(
                vreinterpretq_u16_u32(vandq_u32(vshrq_n_u32::<8>(q), low)),
                vreinterpretq_u16_u32(k),
            );
            let r = vorrq_u32(
                vreinterpretq_u32_u16(vshrq_n_u16::<8>(rb)),
                vandq_u32(vreinterpretq_u32_u16(ag), hi),
            );
            vst1q_u32(d.offset(xi), vaddq_u32(p, r));
        }
        x += 4;
    }
    while x < n {
        let i = x as isize;
        *d.offset(i) = over_one(*s.offset(i), *d.offset(i));
        x += 1;
    }
}

#[cfg(target_arch = "aarch64")]
#[inline(always)]
unsafe fn blend_channel_neon(
    pc: uint8x8_t,
    qc: uint8x8_t,
    sca: uint8x8_t,
    inv: uint8x8_t,
    v1: uint16x8_t,
    v128: uint16x8_t,
) -> uint8x8_t {
    let mut ps = vmull_u8(pc, sca);
    let mut qs = vmull_u8(qc, inv);
    ps = vaddq_u16(ps, v1);
    ps = vshrq_n_u16::<8>(vaddq_u16(ps, vshrq_n_u16::<8>(ps)));
    qs = vaddq_u16(qs, v128);
    qs = vshrq_n_u16::<8>(vaddq_u16(qs, vshrq_n_u16::<8>(qs)));
    vqmovn_u16(vaddq_u16(ps, qs))
}

#[cfg(target_arch = "aarch64")]
unsafe fn alpha_blend_row_neon(d: *mut u32, s: *const u32, n: i32, sca: u8, per_pixel: bool) {
    let mut x = 0;
    let v_sca = vdup_n_u8(sca);
    let v_255 = vdup_n_u8(255);
    let v_1 = vdupq_n_u16(1);
    let v_128 = vdupq_n_u16(128);
    if !per_pixel {
        let v_inv = vdup_n_u8(255 - sca);
        while x + 8 <= n {
            let xi = x as isize;
            let p = vld4_u8(s.offset(xi) as *const u8);
            let q = vld4_u8(d.offset(xi) as *const u8);
            let out = uint8x8x4_t(
                blend_channel_neon(p.0, q.0, v_sca, v_inv, v_1, v_128),
                blend_channel_neon(p.1, q.1, v_sca, v_inv, v_1, v_128),
                blend_channel_neon(p.2, q.2, v_sca, v_inv, v_1, v_128),
                blend_channel_neon(p.3, q.3, v_sca, v_inv, v_1, v_128),
            );
            vst4_u8(d.offset(xi) as *mut u8, out);
            x += 8;
        }
    } else {
        while x + 8 <= n {
            let xi = x as isize;
            let p = vld4_u8(s.offset(xi) as *const u8);
            let q = vld4_u8(d.offset(xi) as *const u8);
            let mut a16 = vmull_u8(p.3, v_sca);
            a16 = vaddq_u16(a16, v_1);
            a16 = vaddq_u16(a16, vshrq_n_u16::<8>(a16));
            let inv = vsub_u8(v_255, vshrn_n_u16::<8>(a16));
            let out = uint8x8x4_t(
                blend_channel_neon(p.0, q.0, v_sca, inv, v_1, v_128),
                blend_channel_neon(p.1, q.1, v_sca, inv, v_1, v_128),
                blend_channel_neon(p.2, q.2, v_sca, inv, v_1, v_128),
                blend_channel_neon(p.3, q.3, v_sca, inv, v_1, v_128),
            );
            vst4_u8(d.offset(xi) as *mut u8, out);
            x += 8;
        }
    }
    while x < n {
        let i = x as isize;
        let p = *s.offset(i);
        let q = *d.offset(i);
        let a = if per_pixel {
            div255_trunc((p >> 24) * sca as u32)
        } else {
            sca as u32
        };
        let inv = 255 - a;
        let mut out = 0u32;
        let mut sh = 0;
        while sh < 32 {
            let v = div255_trunc(((p >> sh) & 255) * sca as u32)
                + div255_round(((q >> sh) & 255) * inv);
            out |= v.min(255) << sh;
            sh += 8;
        }
        *d.offset(i) = out;
        x += 1;
    }
}

#[cfg(target_arch = "aarch64")]
unsafe fn transparent_blit_row_neon(d: *mut u32, s: *const u32, n: i32, key: u32) {
    let mut x = 0;
    let v_key = vdupq_n_u32(key);
    let v_mask = vdupq_n_u32(0x00FF_FFFF);
    while x + 4 <= n {
        let xi = x as isize;
        let p = vld1q_u32(s.offset(xi));
        let q = vld1q_u32(d.offset(xi));
        let eq = vceqq_u32(vandq_u32(p, v_mask), v_key);
        vst1q_u32(d.offset(xi), vbslq_u32(eq, q, p));
        x += 4;
    }
    while x < n {
        let i = x as isize;
        let p = *s.offset(i);
        if (p & 0x00FF_FFFF) != key {
            *d.offset(i) = p;
        }
        x += 1;
    }
}

#[cfg(target_arch = "aarch64")]
unsafe fn mix_row_neon(d: *mut u32, s: *const u32, n: i32, alpha: u8) {
    if n <= 0 {
        return;
    }
    let mut x = 0;
    let va = vdup_n_u8(alpha);
    let vi = vdup_n_u8(255 - alpha);
    let v128 = vdupq_n_u16(128);
    while x + 8 <= n {
        let xi = x as isize;
        let p = vld4_u8(s.offset(xi) as *const u8);
        let q = vld4_u8(d.offset(xi) as *const u8);
        let mixc = |pc: uint8x8_t, qc: uint8x8_t| -> uint8x8_t {
            let mut sum = vmlal_u8(vmull_u8(pc, va), qc, vi);
            sum = vaddq_u16(sum, v128);
            vshrn_n_u16::<8>(vaddq_u16(sum, vshrq_n_u16::<8>(sum)))
        };
        let out = uint8x8x4_t(mixc(p.0, q.0), mixc(p.1, q.1), mixc(p.2, q.2), vdup_n_u8(0));
        vst4_u8(d.offset(xi) as *mut u8, out);
        x += 8;
    }
    let a = alpha as u32;
    let inv = 255 - a;
    while x < n {
        let i = x as isize;
        let p = *s.offset(i);
        let q = *d.offset(i);
        let rb = mix_two(p & 0x00FF_00FF, q & 0x00FF_00FF, a, inv);
        let g = mix_two((p >> 8) & 0xFF, (q >> 8) & 0xFF, a, inv) << 8;
        *d.offset(i) = rb | g;
        x += 1;
    }
}

#[cfg(target_arch = "aarch64")]
const SWIZZLE: [u8; 16] = [2, 1, 0, 3, 6, 5, 4, 7, 10, 9, 8, 11, 14, 13, 12, 15];

#[cfg(target_arch = "aarch64")]
unsafe fn swap_rb_row_neon(out: *mut u32, input: *const u32, n: i32, opaque: u32) {
    let mut i = 0;
    let idx = vld1q_u8(SWIZZLE.as_ptr());
    let src = input as *const u8;
    let dst = out as *mut u8;
    if opaque != 0 {
        let v_op = vdupq_n_u32(opaque);
        while i + 16 <= n {
            let b = i as isize * 4;
            let p0 = vqtbl1q_u8(vld1q_u8(src.offset(b)), idx);
            let p1 = vqtbl1q_u8(vld1q_u8(src.offset(b + 16)), idx);
            let p2 = vqtbl1q_u8(vld1q_u8(src.offset(b + 32)), idx);
            let p3 = vqtbl1q_u8(vld1q_u8(src.offset(b + 48)), idx);
            vst1q_u32(out.offset(i as isize), vorrq_u32(vreinterpretq_u32_u8(p0), v_op));
            vst1q_u32(
                out.offset(i as isize + 4),
                vorrq_u32(vreinterpretq_u32_u8(p1), v_op),
            );
            vst1q_u32(
                out.offset(i as isize + 8),
                vorrq_u32(vreinterpretq_u32_u8(p2), v_op),
            );
            vst1q_u32(
                out.offset(i as isize + 12),
                vorrq_u32(vreinterpretq_u32_u8(p3), v_op),
            );
            i += 16;
        }
        while i + 4 <= n {
            let b = i as isize * 4;
            let p = vqtbl1q_u8(vld1q_u8(src.offset(b)), idx);
            vst1q_u32(
                out.offset(i as isize),
                vorrq_u32(vreinterpretq_u32_u8(p), v_op),
            );
            i += 4;
        }
    } else {
        while i + 16 <= n {
            let b = i as isize * 4;
            let p0 = vqtbl1q_u8(vld1q_u8(src.offset(b)), idx);
            let p1 = vqtbl1q_u8(vld1q_u8(src.offset(b + 16)), idx);
            let p2 = vqtbl1q_u8(vld1q_u8(src.offset(b + 32)), idx);
            let p3 = vqtbl1q_u8(vld1q_u8(src.offset(b + 48)), idx);
            vst1q_u8(dst.offset(b), p0);
            vst1q_u8(dst.offset(b + 16), p1);
            vst1q_u8(dst.offset(b + 32), p2);
            vst1q_u8(dst.offset(b + 48), p3);
            i += 16;
        }
        while i + 4 <= n {
            let b = i as isize * 4;
            vst1q_u8(dst.offset(b), vqtbl1q_u8(vld1q_u8(src.offset(b)), idx));
            i += 4;
        }
    }
    while i < n {
        let k = i as isize;
        let p = *input.offset(k);
        *out.offset(k) = (p & 0xFF00_FF00) | ((p >> 16) & 0xFF) | ((p & 0xFF) << 16) | opaque;
        i += 1;
    }
}

#[cfg(target_arch = "aarch64")]
unsafe fn fill_rop_row_neon(d: *mut u32, n: i32, pat: u32, code: u32) {
    if n <= 0 {
        return;
    }
    let c00 = if code & 0x01 != 0 { !0u32 } else { 0 };
    let c01 = if code & 0x02 != 0 { !0u32 } else { 0 };
    let c10 = if code & 0x10 != 0 { !0u32 } else { 0 };
    let c11 = if code & 0x20 != 0 { !0u32 } else { 0 };
    let b = (pat & c10) | (!pat & c00);
    let a = ((pat & c11) | (!pat & c01)) ^ b;
    let mut x = 0;
    let vb = vdupq_n_u32(b);
    if a == 0 {
        while x + 4 <= n {
            vst1q_u32(d.offset(x as isize), vb);
            x += 4;
        }
    } else if a == !0u32 {
        while x + 4 <= n {
            let xi = x as isize;
            vst1q_u32(d.offset(xi), veorq_u32(vld1q_u32(d.offset(xi)), vb));
            x += 4;
        }
    } else {
        let va = vdupq_n_u32(a);
        while x + 4 <= n {
            let xi = x as isize;
            vst1q_u32(
                d.offset(xi),
                veorq_u32(vandq_u32(vld1q_u32(d.offset(xi)), va), vb),
            );
            x += 4;
        }
    }
    while x < n {
        let i = x as isize;
        *d.offset(i) = (*d.offset(i) & a) ^ b;
        x += 1;
    }
}

#[cfg(target_arch = "aarch64")]
unsafe fn blit_rop_row_neon(d: *mut u32, s: *const u32, n: i32, pat: u32, code: u32) {
    if n <= 0 {
        return;
    }
    let mut x = 0;
    match code {
        0x00 => core::ptr::write_bytes(d as *mut u8, 0, n as usize * 4),
        0xFF => core::ptr::write_bytes(d as *mut u8, 0xFF, n as usize * 4),
        0xCC => {
            if d as *const u32 != s {
                core::ptr::copy_nonoverlapping(s, d, n as usize);
            }
        }
        0xF0 => {
            while x < n {
                *d.offset(x as isize) = pat;
                x += 1;
            }
        }
        0x55 => {
            while x + 4 <= n {
                let xi = x as isize;
                vst1q_u32(d.offset(xi), vmvnq_u32(vld1q_u32(d.offset(xi))));
                x += 4;
            }
            while x < n {
                let i = x as isize;
                *d.offset(i) = !*d.offset(i);
                x += 1;
            }
        }
        0x33 => {
            while x + 4 <= n {
                let xi = x as isize;
                vst1q_u32(d.offset(xi), vmvnq_u32(vld1q_u32(s.offset(xi))));
                x += 4;
            }
            while x < n {
                let i = x as isize;
                *d.offset(i) = !*s.offset(i);
                x += 1;
            }
        }
        0xEE => {
            while x + 4 <= n {
                let xi = x as isize;
                vst1q_u32(
                    d.offset(xi),
                    vorrq_u32(vld1q_u32(s.offset(xi)), vld1q_u32(d.offset(xi))),
                );
                x += 4;
            }
            while x < n {
                let i = x as isize;
                *d.offset(i) |= *s.offset(i);
                x += 1;
            }
        }
        0x88 => {
            while x + 4 <= n {
                let xi = x as isize;
                vst1q_u32(
                    d.offset(xi),
                    vandq_u32(vld1q_u32(s.offset(xi)), vld1q_u32(d.offset(xi))),
                );
                x += 4;
            }
            while x < n {
                let i = x as isize;
                *d.offset(i) &= *s.offset(i);
                x += 1;
            }
        }
        0x66 => {
            while x + 4 <= n {
                let xi = x as isize;
                vst1q_u32(
                    d.offset(xi),
                    veorq_u32(vld1q_u32(s.offset(xi)), vld1q_u32(d.offset(xi))),
                );
                x += 4;
            }
            while x < n {
                let i = x as isize;
                *d.offset(i) ^= *s.offset(i);
                x += 1;
            }
        }
        0x44 => {
            while x + 4 <= n {
                let xi = x as isize;
                vst1q_u32(
                    d.offset(xi),
                    vbicq_u32(vld1q_u32(s.offset(xi)), vld1q_u32(d.offset(xi))),
                );
                x += 4;
            }
            while x < n {
                let i = x as isize;
                *d.offset(i) = *s.offset(i) & !*d.offset(i);
                x += 1;
            }
        }
        0xC0 => {
            let vp = vdupq_n_u32(pat);
            while x + 4 <= n {
                let xi = x as isize;
                vst1q_u32(d.offset(xi), vandq_u32(vp, vld1q_u32(s.offset(xi))));
                x += 4;
            }
            while x < n {
                let i = x as isize;
                *d.offset(i) = pat & *s.offset(i);
                x += 1;
            }
        }
        0xBB => {
            while x + 4 <= n {
                let xi = x as isize;
                vst1q_u32(
                    d.offset(xi),
                    vornq_u32(vld1q_u32(d.offset(xi)), vld1q_u32(s.offset(xi))),
                );
                x += 4;
            }
            while x < n {
                let i = x as isize;
                *d.offset(i) = !*s.offset(i) | *d.offset(i);
                x += 1;
            }
        }
        0x5A => fill_rop_row_neon(d, n, pat, code),
        _ => {
            while x < n {
                let i = x as isize;
                *d.offset(i) = rop3_fast(code, pat, *s.offset(i), *d.offset(i));
                x += 1;
            }
        }
    }
}

#[cfg(target_arch = "aarch64")]
unsafe fn text_alpha_row_neon(row: *mut u32, a: *const u8, n: i32, pixel: u32) {
    if n <= 0 {
        return;
    }
    let sr = (pixel >> 16) & 0xFF;
    let sg = (pixel >> 8) & 0xFF;
    let sb = pixel & 0xFF;
    let mut xx = 0;
    let v_sr = vdup_n_u8(sr as u8);
    let v_sg = vdup_n_u8(sg as u8);
    let v_sb = vdup_n_u8(sb as u8);
    let v_255 = vdup_n_u8(255);
    let v_250 = vdup_n_u8(250);
    let v_1 = vdupq_n_u16(1);
    let v_px = vdupq_n_u32(pixel);
    let v_zero = vdup_n_u8(0);
    while xx + 8 <= n {
        let xi = xx as isize;
        let al = vld1_u8(a.offset(xi));
        if vmaxv_u8(al) == 0 {
            xx += 8;
            continue;
        }
        if vminv_u8(al) >= 250 {
            vst1q_u32(row.offset(xi), v_px);
            vst1q_u32(row.offset(xi + 4), v_px);
            xx += 8;
            continue;
        }
        let inv = vsub_u8(v_255, al);
        let q = vld4_u8(row.offset(xi) as *const u8);
        let mut b = vmlal_u8(vmull_u8(v_sb, al), q.0, inv);
        let mut g = vmlal_u8(vmull_u8(v_sg, al), q.1, inv);
        let mut r = vmlal_u8(vmull_u8(v_sr, al), q.2, inv);
        b = vaddq_u16(b, v_1);
        b = vaddq_u16(b, vshrq_n_u16::<8>(b));
        g = vaddq_u16(g, v_1);
        g = vaddq_u16(g, vshrq_n_u16::<8>(g));
        r = vaddq_u16(r, v_1);
        r = vaddq_u16(r, vshrq_n_u16::<8>(r));
        let m_zero = vceq_u8(al, v_zero);
        let m_solid = vcge_u8(al, v_250);
        let ob = vbsl_u8(m_solid, v_sb, vbsl_u8(m_zero, q.0, vshrn_n_u16::<8>(b)));
        let og = vbsl_u8(m_solid, v_sg, vbsl_u8(m_zero, q.1, vshrn_n_u16::<8>(g)));
        let orr = vbsl_u8(m_solid, v_sr, vbsl_u8(m_zero, q.2, vshrn_n_u16::<8>(r)));
        let oa = vbsl_u8(m_zero, q.3, v_zero);
        vst4_u8(row.offset(xi) as *mut u8, uint8x8x4_t(ob, og, orr, oa));
        xx += 8;
    }
    while xx < n {
        let i = xx as isize;
        let al = *a.offset(i) as u32;
        if al == 0 {
            xx += 1;
            continue;
        }
        if al >= 250 {
            *row.offset(i) = pixel;
            xx += 1;
            continue;
        }
        let dst = *row.offset(i);
        let inv = 255 - al;
        let dr = div255_trunc(sr * al + ((dst >> 16) & 0xFF) * inv);
        let dg = div255_trunc(sg * al + ((dst >> 8) & 0xFF) * inv);
        let db = div255_trunc(sb * al + (dst & 0xFF) * inv);
        *row.offset(i) = (dr << 16) | (dg << 8) | db;
        xx += 1;
    }
}

// ---- C entry points ----

#[no_mangle]
pub unsafe extern "C" fn nativent_over_row(d: *mut u32, s: *const u32, n: i32, solid: u32) {
    if n <= 0 {
        return;
    }
    #[cfg(target_arch = "aarch64")]
    over_row_neon(d, s, n, solid);
    #[cfg(not(target_arch = "aarch64"))]
    over_row_scalar(d, s, n, solid);
}

#[no_mangle]
pub unsafe extern "C" fn nativent_alpha_blend_row(
    d: *mut u32,
    s: *const u32,
    n: i32,
    sca: u8,
    per_pixel: bool,
) {
    if n <= 0 {
        return;
    }
    #[cfg(target_arch = "aarch64")]
    alpha_blend_row_neon(d, s, n, sca, per_pixel);
    #[cfg(not(target_arch = "aarch64"))]
    alpha_blend_row_scalar(d, s, n, sca, per_pixel);
}

#[no_mangle]
pub unsafe extern "C" fn nativent_transparent_blit_row(d: *mut u32, s: *const u32, n: i32, key: u32) {
    if n <= 0 {
        return;
    }
    #[cfg(target_arch = "aarch64")]
    transparent_blit_row_neon(d, s, n, key);
    #[cfg(not(target_arch = "aarch64"))]
    transparent_blit_row_scalar(d, s, n, key);
}

#[no_mangle]
pub unsafe extern "C" fn nativent_mix_row(d: *mut u32, s: *const u32, n: i32, alpha: u8) {
    if n <= 0 {
        return;
    }
    #[cfg(target_arch = "aarch64")]
    mix_row_neon(d, s, n, alpha);
    #[cfg(not(target_arch = "aarch64"))]
    mix_row_scalar(d, s, n, alpha);
}

#[no_mangle]
pub unsafe extern "C" fn nativent_swap_rb_row(out: *mut u32, input: *const u32, n: i32, opaque: u32) {
    if n <= 0 {
        return;
    }
    #[cfg(target_arch = "aarch64")]
    swap_rb_row_neon(out, input, n, opaque);
    #[cfg(not(target_arch = "aarch64"))]
    swap_rb_row_scalar(out, input, n, opaque);
}

#[no_mangle]
pub unsafe extern "C" fn nativent_fill_rop_row(d: *mut u32, n: i32, pat: u32, code: u32) {
    if n <= 0 {
        return;
    }
    #[cfg(target_arch = "aarch64")]
    fill_rop_row_neon(d, n, pat, code);
    #[cfg(not(target_arch = "aarch64"))]
    fill_rop_row_scalar(d, n, pat, code);
}

#[no_mangle]
pub unsafe extern "C" fn nativent_blit_rop_row(
    d: *mut u32,
    s: *const u32,
    n: i32,
    pat: u32,
    code: u32,
) {
    if n <= 0 {
        return;
    }
    #[cfg(target_arch = "aarch64")]
    blit_rop_row_neon(d, s, n, pat, code);
    #[cfg(not(target_arch = "aarch64"))]
    blit_rop_row_scalar(d, s, n, pat, code);
}

#[no_mangle]
pub unsafe extern "C" fn nativent_text_alpha_row(row: *mut u32, a: *const u8, n: i32, pixel: u32) {
    if n <= 0 {
        return;
    }
    #[cfg(target_arch = "aarch64")]
    text_alpha_row_neon(row, a, n, pixel);
    #[cfg(not(target_arch = "aarch64"))]
    text_alpha_row_scalar(row, a, n, pixel);
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::vec;
    use std::vec::Vec;

    struct Rng(u64);
    impl Rng {
        fn next(&mut self) -> u32 {
            self.0 = self.0.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
            (self.0 >> 32) as u32
        }
        fn bytes(&mut self, n: usize) -> Vec<u32> {
            (0..n).map(|_| self.next()).collect()
        }
    }

    fn ref_over_one(s: u32, d: u32) -> u32 {
        let k = 256 - (s >> 24) - (s >> 31);
        s.wrapping_add((((d & 0xFF00FF).wrapping_mul(k) >> 8) & 0xFF00FF) | (((d >> 8) & 0xFF00FF).wrapping_mul(k) & 0xFF00FF00))
    }

    fn ref_alpha_blend(p: u32, q: u32, sca: u8, per_pixel: bool) -> u32 {
        let tr = |v: u32| (v + 1 + (v >> 8)) >> 8;
        let rd = |v: u32| (v + 128 + ((v + 128) >> 8)) >> 8;
        let a = if per_pixel { tr((p >> 24) * sca as u32) } else { sca as u32 };
        let inv = 255 - a;
        let mut out = 0;
        for sh in (0..32).step_by(8) {
            let v = tr(((p >> sh) & 255) * sca as u32) + rd(((q >> sh) & 255) * inv);
            out |= v.min(255) << sh;
        }
        out
    }

    fn ref_rop3(code: u32, p: u32, s: u32, d: u32) -> u32 {
        let mut out = 0u32;
        for bit in 0..8u32 {
            let (mb, sb, db) = ((bit & 4) != 0, (bit & 2) != 0, (bit & 1) != 0);
            let v = (if mb { p } else { !p }) & (if sb { s } else { !s }) & (if db { d } else { !d });
            if code & (1 << bit) != 0 {
                out |= v;
            }
        }
        out
    }

    fn ref_text_alpha(dst: u32, al: u8, pixel: u32) -> u32 {
        if al == 0 {
            return dst;
        }
        if al >= 250 {
            return pixel;
        }
        let tr = |v: u32| (v + 1 + (v >> 8)) >> 8;
        let inv = 255 - al as u32;
        let ch = |sh: u32| tr(((pixel >> sh) & 0xFF) * al as u32 + ((dst >> sh) & 0xFF) * inv) << sh;
        (ch(16) | ch(8) | ch(0)) & 0x00FF_FFFF
    }

    #[test]
    fn over_row_matches_reference() {
        let mut rng = Rng(0x1234_5678_9ABC_DEF0);
        for n in (0..=70).chain([127, 128, 129, 255, 256, 257, 1000]) {
            for &solid in &[0u32, 0xFF00_0000, 0x8000_0000, 0xFF00_00FF, u32::MAX] {
                let s: Vec<u32> = (0..n)
                    .map(|i| match i % 7 {
                        0 => 0,
                        1 => 0xFF00_0000 | (rng.next() & 0xFFFFFF),
                        2 => 0x0100_0001,
                        3 => 0x7F00_0000,
                        _ => rng.next(),
                    })
                    .collect();
                let d0 = rng.bytes(n);
                let mut d = d0.clone();
                unsafe { nativent_over_row(d.as_mut_ptr(), s.as_ptr(), n as i32, solid) };
                for i in 0..n {
                    // As in blend.hpp: only an opaque solid is or-ed into the source; any other value is unused.
                    let want = if solid == 0xFF00_0000 {
                        s[i] | solid
                    } else {
                        ref_over_one(s[i], d0[i])
                    };
                    assert_eq!(d[i], want, "over n={n} solid={solid:#x} i={i}");
                }
            }
        }
    }

    #[test]
    fn alpha_blend_row_matches_reference() {
        let mut rng = Rng(0xDEAD_BEEF_CAFE_F00D);
        for n in (0..=40).chain([63, 64, 65, 79, 80, 81, 333]) {
            for &sca in &[0u8, 1, 2, 127, 128, 254, 255] {
                for per_pixel in [false, true] {
                    let s: Vec<u32> = (0..n)
                        .map(|i| match i % 5 {
                            0 => 0,
                            1 => 0xFF00_0000 | (rng.next() & 0xFFFFFF),
                            2 => 0x80FF_80FF,
                            _ => rng.next(),
                        })
                        .collect();
                    let d0 = rng.bytes(n);
                    let mut d = d0.clone();
                    unsafe {
                        nativent_alpha_blend_row(d.as_mut_ptr(), s.as_ptr(), n as i32, sca, per_pixel)
                    };
                    for i in 0..n {
                        let want = ref_alpha_blend(s[i], d0[i], sca, per_pixel);
                        assert_eq!(d[i], want, "alpha n={n} sca={sca} per={per_pixel} i={i}");
                    }
                }
            }
        }
    }

    #[test]
    fn transparent_blit_row_matches_reference() {
        let mut rng = Rng(0x0BAD_F00D_1357_9BDF);
        for n in (0..=40).chain([63, 64, 65, 200]) {
            let s = rng.bytes(n);
            let d0 = rng.bytes(n);
            let key = s.first().copied().unwrap_or(0) & 0x00FF_FFFF;
            let mut d = d0.clone();
            unsafe { nativent_transparent_blit_row(d.as_mut_ptr(), s.as_ptr(), n as i32, key) };
            for i in 0..n {
                if (s[i] & 0x00FF_FFFF) != key {
                    assert_eq!(d[i], s[i]);
                } else {
                    assert_eq!(d[i], d0[i]);
                }
            }
        }
    }

    #[test]
    fn mix_row_matches_reference() {
        let mut rng = Rng(0x55AA_55AA_1234_4321);
        for n in (0..=40).chain([63, 64, 65, 300]) {
            for &alpha in &[0u8, 1, 33, 128, 254, 255] {
                let s = rng.bytes(n);
                let d0 = rng.bytes(n);
                let mut d = d0.clone();
                unsafe { nativent_mix_row(d.as_mut_ptr(), s.as_ptr(), n as i32, alpha) };
                let a = alpha as u32;
                let inv = 255 - a;
                for i in 0..n {
                    let two = |u: u32, v: u32| -> u32 {
                        let w = u.wrapping_mul(a).wrapping_add(v.wrapping_mul(inv)).wrapping_add(0x800080);
                        (w.wrapping_add((w >> 8) & 0xFF00FF) >> 8) & 0xFF00FF
                    };
                    let p = s[i];
                    let q = d0[i];
                    let want = two(p & 0xFF00FF, q & 0xFF00FF) | (two((p >> 8) & 0xFF, (q >> 8) & 0xFF) << 8);
                    assert_eq!(d[i], want, "mix n={n} alpha={alpha} i={i}");
                }
            }
        }
    }

    #[test]
    fn swap_rb_row_matches_reference() {
        let mut rng = Rng(0xCAFE_BABE_0000_1111);
        for n in (0..=40).chain([63, 64, 65, 130]) {
            for &opaque in &[0u32, 0xFF00_0000, 0x7F00_0000] {
                let s = rng.bytes(n);
                let mut out = vec![0u32; n];
                unsafe { nativent_swap_rb_row(out.as_mut_ptr(), s.as_ptr(), n as i32, opaque) };
                for i in 0..n {
                    let p = s[i];
                    let want = (p & 0xFF00FF00) | ((p >> 16) & 0xFF) | ((p & 0xFF) << 16) | opaque;
                    assert_eq!(out[i], want, "swap n={n} opaque={opaque:#x} i={i}");
                }
                if !s.is_empty() {
                    let mut inplace = s.clone();
                    let ptr = inplace.as_mut_ptr();
                    unsafe { nativent_swap_rb_row(ptr, ptr, n as i32, opaque) };
                    assert_eq!(inplace, out);
                }
            }
        }
    }

    #[test]
    fn fill_rop_row_matches_reference() {
        let mut rng = Rng(0x1111_2222_3333_4444);
        for code in 0..=255u32 {
            let pat = rng.next();
            for n in [0usize, 1, 3, 4, 5, 15, 16, 17, 33] {
                let d0 = rng.bytes(n);
                let mut d = d0.clone();
                unsafe { nativent_fill_rop_row(d.as_mut_ptr(), n as i32, pat, code) };
                for i in 0..n {
                    assert_eq!(d[i], ref_rop3(code, pat, 0, d0[i]), "fill code={code:#x} n={n} i={i}");
                }
            }
        }
    }

    #[test]
    fn blit_rop_row_matches_reference() {
        let mut rng = Rng(0x9999_8888_7777_6666);
        for code in 0..=255u32 {
            let pat = rng.next();
            for n in [0usize, 1, 2, 3, 4, 5, 7, 8, 15, 16, 17, 31, 32, 33] {
                let s = rng.bytes(n);
                let d0 = rng.bytes(n);
                let mut d = d0.clone();
                unsafe { nativent_blit_rop_row(d.as_mut_ptr(), s.as_ptr(), n as i32, pat, code) };
                for i in 0..n {
                    assert_eq!(d[i], ref_rop3(code, pat, s[i], d0[i]), "blit code={code:#x} n={n} i={i}");
                }
                let mut same = s.clone();
                let ptr = same.as_mut_ptr();
                unsafe { nativent_blit_rop_row(ptr, ptr, n as i32, pat, code) };
                for i in 0..n {
                    assert_eq!(same[i], ref_rop3(code, pat, s[i], s[i]), "blit in place code={code:#x} n={n} i={i}");
                }
            }
        }
    }

    #[test]
    fn text_alpha_row_matches_reference() {
        let mut rng = Rng(0xABCD_EF01_2345_6789);
        let pixels = [0xFF00_0000u32, 0x0012_3456, 0xFFFF_FFFF, 0x8000_8000];
        for n in (0..=40).chain([63, 64, 65, 200]) {
            for &pixel in &pixels {
                let d0 = rng.bytes(n);
                let alphas: Vec<u8> = (0..n)
                    .map(|i| match i % 8 {
                        0 => 0,
                        1 => 250,
                        2 => 255,
                        3 => 249,
                        4 => 1,
                        _ => (rng.next() & 0xFF) as u8,
                    })
                    .collect();
                let mut d = d0.clone();
                unsafe { nativent_text_alpha_row(d.as_mut_ptr(), alphas.as_ptr(), n as i32, pixel) };
                for i in 0..n {
                    assert_eq!(d[i], ref_text_alpha(d0[i], alphas[i], pixel), "text n={n} pixel={pixel:#x} i={i}");
                }
            }
        }
    }

    #[test]
    fn zero_length_touches_nothing() {
        unsafe {
            nativent_over_row(core::ptr::null_mut(), core::ptr::null(), 0, 0);
            nativent_over_row(core::ptr::null_mut(), core::ptr::null(), -5, 0);
            nativent_alpha_blend_row(core::ptr::null_mut(), core::ptr::null(), 0, 128, true);
            nativent_transparent_blit_row(core::ptr::null_mut(), core::ptr::null(), 0, 0);
            nativent_mix_row(core::ptr::null_mut(), core::ptr::null(), 0, 128);
            nativent_swap_rb_row(core::ptr::null_mut(), core::ptr::null(), 0, 0);
            nativent_fill_rop_row(core::ptr::null_mut(), 0, 0, 0x55);
            nativent_blit_rop_row(core::ptr::null_mut(), core::ptr::null(), 0, 0, 0xCC);
            nativent_text_alpha_row(core::ptr::null_mut(), core::ptr::null(), 0, 0);
        }
    }
}
