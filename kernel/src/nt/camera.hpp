// The camera device, \Device\PntCamera: driver/common/camera.hpp.
#pragma once

#include "../file.hpp"
#include "../nt.hpp"

namespace pn {
void camera_open(File& f);
NTSTATUS camera_ioctl(File& f, u32 code, u64 in, u32 in_len, u64 out, u32 out_len, u64& info);
}  // namespace pn
