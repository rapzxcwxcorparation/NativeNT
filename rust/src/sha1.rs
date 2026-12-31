// SHA-1 for the image unpacker. The round function and buffering follow setup/sha1.cpp, and the
// streaming state has the same C layout so C++ owns it without allocating.

#[repr(C)]
pub struct Sha1Ctx {
    h: [u32; 5],
    rest: [u8; 64],
    have: usize,
    total: u64,
}

const INIT: [u32; 5] = [0x67452301, 0xEFCDAB89, 0x98BADCFE, 0x10325476, 0xC3D2E1F0];

#[inline(always)]
fn block(h: &mut [u32; 5], p: &[u8]) {
    let mut w = [0u32; 80];
    let mut i = 0;
    while i < 16 {
        w[i] = u32::from_be_bytes([p[4 * i], p[4 * i + 1], p[4 * i + 2], p[4 * i + 3]]);
        i += 1;
    }
    let mut i = 16;
    while i < 80 {
        w[i] = (w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16]).rotate_left(1);
        i += 1;
    }
    let mut a = h[0];
    let mut b = h[1];
    let mut c = h[2];
    let mut d = h[3];
    let mut e = h[4];
    let mut i = 0;
    while i < 80 {
        let (f, k) = if i < 20 {
            ((b & c) | (!b & d), 0x5A82_7999)
        } else if i < 40 {
            (b ^ c ^ d, 0x6ED9_EBA1)
        } else if i < 60 {
            ((b & c) | (b & d) | (c & d), 0x8F1B_BCDC)
        } else {
            (b ^ c ^ d, 0xCA62_C1D6)
        };
        let t = a.rotate_left(5).wrapping_add(f).wrapping_add(e).wrapping_add(k).wrapping_add(w[i]);
        e = d;
        d = c;
        c = b.rotate_left(30);
        b = a;
        a = t;
        i += 1;
    }
    h[0] = h[0].wrapping_add(a);
    h[1] = h[1].wrapping_add(b);
    h[2] = h[2].wrapping_add(c);
    h[3] = h[3].wrapping_add(d);
    h[4] = h[4].wrapping_add(e);
}

/// Resets `c` to the initial SHA-1 state.
#[no_mangle]
pub unsafe extern "C" fn nativent_sha1_init(c: *mut Sha1Ctx) {
    if c.is_null() {
        return;
    }
    let ctx = &mut *c;
    ctx.h = INIT;
    ctx.rest = [0u8; 64];
    ctx.have = 0;
    ctx.total = 0;
}

/// Adds `n` bytes at `data` to the hash in `c`.
#[no_mangle]
pub unsafe extern "C" fn nativent_sha1_add(c: *mut Sha1Ctx, data: *const u8, n: usize) {
    if c.is_null() || n == 0 {
        return;
    }
    let ctx = &mut *c;
    let mut p = data;
    let mut left = n;
    ctx.total = ctx.total.wrapping_add(n as u64);
    if ctx.have != 0 {
        let mut k = 64 - ctx.have;
        if k > left {
            k = left;
        }
        core::ptr::copy_nonoverlapping(p, ctx.rest.as_mut_ptr().add(ctx.have), k);
        ctx.have += k;
        p = p.add(k);
        left -= k;
        if ctx.have < 64 {
            return;
        }
        let rest = ctx.rest;
        block(&mut ctx.h, &rest);
        ctx.have = 0;
    }
    while left >= 64 {
        let block_bytes = core::slice::from_raw_parts(p, 64);
        block(&mut ctx.h, block_bytes);
        p = p.add(64);
        left -= 64;
    }
    if left != 0 {
        core::ptr::copy_nonoverlapping(p, ctx.rest.as_mut_ptr(), left);
        ctx.have = left;
    }
}

/// Finishes the hash and writes its 20 bytes to `out`.
#[no_mangle]
pub unsafe extern "C" fn nativent_sha1_done(c: *mut Sha1Ctx, out: *mut u8) {
    if c.is_null() || out.is_null() {
        return;
    }
    let ctx = &mut *c;
    let bits = ctx.total.wrapping_mul(8);
    let mark = [0x80u8; 1];
    nativent_sha1_add(c, mark.as_ptr(), 1);
    let zero = [0u8; 64];
    let pad = (120 - ctx.have) % 64;
    if pad != 0 {
        nativent_sha1_add(c, zero.as_ptr(), pad);
    }
    let mut len = [0u8; 8];
    let mut i = 0;
    while i < 8 {
        len[i] = (bits >> (56 - 8 * i)) as u8;
        i += 1;
    }
    nativent_sha1_add(c, len.as_ptr(), 8);
    let mut i = 0;
    while i < 20 {
        *out.add(i) = (ctx.h[i / 4] >> (24 - 8 * (i % 4))) as u8;
        i += 1;
    }
}

/// One-shot SHA-1 over `data`, writing 20 bytes to `out`.
#[no_mangle]
pub unsafe extern "C" fn nativent_sha1(data: *const u8, n: usize, out: *mut u8) {
    let mut ctx = Sha1Ctx { h: INIT, rest: [0u8; 64], have: 0, total: 0 };
    nativent_sha1_add(&mut ctx, data, n);
    nativent_sha1_done(&mut ctx, out);
}

#[cfg(test)]
mod tests {
    use super::*;

    fn hex(d: &[u8]) -> std::string::String {
        let mut s = std::string::String::new();
        for b in d {
            s.push_str(&std::format!("{:02x}", b));
        }
        s
    }

    fn digest_chunks(chunks: &[&[u8]]) -> [u8; 20] {
        let mut out = [0u8; 20];
        unsafe {
            let mut ctx = core::mem::zeroed::<Sha1Ctx>();
            nativent_sha1_init(&mut ctx);
            for c in chunks {
                nativent_sha1_add(&mut ctx, c.as_ptr(), c.len());
            }
            nativent_sha1_done(&mut ctx, out.as_mut_ptr());
        }
        out
    }

    #[test]
    fn known_vectors() {
        let cases: [(&[u8], &str); 6] = [
            (b"", "da39a3ee5e6b4b0d3255bfef95601890afd80709"),
            (b"abc", "a9993e364706816aba3e25717850c26c9cd0d89d"),
            (b"abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq", "84983e441c3bd26ebaae4aa1f95129e5e54670f1"),
            (b"a", "86f7e437faa5a7fce15d1ddcb9eaeaea377667b8"),
            (b"0123456789abcdef0123456789abcdef01234567", "158b484ae1f6f64f89da22397d25fbdafad02252"),
            (b"The quick brown fox jumps over the lazy dog", "2fd4e1c67a2d28fced849ee1bb76e7391b93eb12"),
        ];
        for (data, want) in cases {
            let mut out = [0u8; 20];
            unsafe { nativent_sha1(data.as_ptr(), data.len(), out.as_mut_ptr()) };
            assert_eq!(hex(&out), want, "sha1({})", std::string::String::from_utf8_lossy(data));
        }
        let million = std::vec![b'a'; 1_000_000];
        let mut out = [0u8; 20];
        unsafe { nativent_sha1(million.as_ptr(), million.len(), out.as_mut_ptr()) };
        assert_eq!(hex(&out), "34aa973cd4c4daa4f61eeb2bdbad27316534016f");
    }

    #[test]
    fn streaming_matches_one_shot() {
        let data: std::vec::Vec<u8> = (0..10_000u32).map(|i| (i * 37 + 11) as u8).collect();
        let mut whole = [0u8; 20];
        unsafe { nativent_sha1(data.as_ptr(), data.len(), whole.as_mut_ptr()) };
        let mut pos = 0usize;
        let mut sizes = [1usize, 3, 7, 55, 64, 65, 127, 128, 1000, 5].iter().copied().cycle();
        let mut chunks: std::vec::Vec<&[u8]> = std::vec::Vec::new();
        while pos < data.len() {
            let n = std::cmp::min(sizes.next().unwrap(), data.len() - pos);
            chunks.push(&data[pos..pos + n]);
            pos += n;
        }
        assert_eq!(digest_chunks(&chunks), whole);
    }
}
