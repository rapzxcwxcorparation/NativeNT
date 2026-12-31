// Fast paths shared by the phone app and the desktop builds: pixel compositing for the Windows
// display driver and SHA-1 for unpacking Windows images. No std: callers on Android do not carry
// Rust's runtime into the static kernel and setup binaries.
#![cfg_attr(not(feature = "std"), no_std)]

#[cfg(not(feature = "std"))]
#[panic_handler]
fn panic(_: &core::panic::PanicInfo<'_>) -> ! {
    loop {}
}

// compiler_builtins refers to this even when nothing unwinds; the kernel and setup binaries come with no unwinder.
#[cfg(not(feature = "std"))]
#[no_mangle]
pub extern "C" fn rust_eh_personality() {}

pub mod blend;
pub mod sha1;
