// What the camera's Windows side shares: the class Windows creates for the virtual camera, and the
// media foundation pieces that the Windows SDK headers of zig are too old to name.
#pragma once

#include <windows.h>

#include <mfapi.h>
#include <mfidl.h>
#include <mfobjects.h>
#include <mftransform.h>
#include <ks.h>

// The CLSID Windows' frame server creates through DllGetClassObject. It is also the source id that
// pntcam.exe gives MFCreateVirtualCamera.
#define PNT_CAMERA_CLSID_STRING L"{B6A1C2D3-4E5F-4A6B-8C7D-9E0F1A2B3C4D}"
static const GUID PNT_CAMERA_CLSID = {0xB6A1C2D3, 0x4E5F, 0x4A6B, {0x8C, 0x7D, 0x9E, 0x0F, 0x1A, 0x2B, 0x3C, 0x4D}};

// Windows 11 22H2 interfaces the headers here leave out.
MIDL_INTERFACE("FBB03414-D13B-4786-8319-5AC51FC0A136")
IMFMediaSource2 : public IMFMediaSourceEx {
public:
    virtual HRESULT STDMETHODCALLTYPE SetMediaType(DWORD dwStreamID, IMFMediaType* pMediaType) = 0;
};
__CRT_UUID_DECL(IMFMediaSource2, 0xFBB03414, 0xD13B, 0x4786, 0x83, 0x19, 0x5A, 0xC5, 0x1F, 0xC0, 0xA1, 0x36)

MIDL_INTERFACE("C5BC37D6-75C7-46A1-A132-81B5F723C20F")
IMFMediaStream2 : public IMFMediaStream {
public:
    virtual HRESULT STDMETHODCALLTYPE SetStreamState(MF_STREAM_STATE value) = 0;
    virtual HRESULT STDMETHODCALLTYPE GetStreamState(MF_STREAM_STATE* value) = 0;
};
__CRT_UUID_DECL(IMFMediaStream2, 0xC5BC37D6, 0x75C7, 0x46A1, 0xA1, 0x32, 0x81, 0xB5, 0xF7, 0x23, 0xC2, 0x0F)

MIDL_INTERFACE("03910848-AB16-4611-B100-17B88AE2F248")
IMFRealTimeClientEx : public IUnknown {
public:
    virtual HRESULT STDMETHODCALLTYPE RegisterThreadsEx(DWORD* pdwTaskIndex, LPCWSTR wszClassName, LONG lBasePriority) = 0;
    virtual HRESULT STDMETHODCALLTYPE UnregisterThreads() = 0;
    virtual HRESULT STDMETHODCALLTYPE SetWorkQueueEx(DWORD dwMultithreadedWorkQueueId, LONG lWorkItemBasePriority) = 0;
};
__CRT_UUID_DECL(IMFRealTimeClientEx, 0x03910848, 0xAB16, 0x4611, 0xB1, 0x00, 0x17, 0xB8, 0x8A, 0xE2, 0xF2, 0x48)

// IKsControl from ksproxy.h, as a C++ interface.
MIDL_INTERFACE("28F54685-06FD-11D2-B27A-00A0C9223196")
IKsControl : public IUnknown {
public:
    virtual HRESULT STDMETHODCALLTYPE KsProperty(PKSPROPERTY Property, ULONG PropertyLength, LPVOID PropertyData,
                                                 ULONG DataLength, ULONG* BytesReturned) = 0;
    virtual HRESULT STDMETHODCALLTYPE KsMethod(PKSMETHOD Method, ULONG MethodLength, LPVOID MethodData, ULONG DataLength,
                                               ULONG* BytesReturned) = 0;
    virtual HRESULT STDMETHODCALLTYPE KsEvent(PKSEVENT Event, ULONG EventLength, LPVOID EventData, ULONG DataLength,
                                              ULONG* BytesReturned) = 0;
};
__CRT_UUID_DECL(IKsControl, 0x28F54685, 0x06FD, 0x11D2, 0xB2, 0x7A, 0x00, 0xA0, 0xC9, 0x22, 0x31, 0x96)

// Device stream attributes of Windows 11's camera frame server.
static const GUID PNT_DEVICESTREAM_STREAM_CATEGORY = {0x2939e7b8, 0xa62e, 0x4579, {0xb6, 0x74, 0xd4, 0x07, 0x3d, 0xfa, 0xbb, 0xba}};
static const GUID PNT_DEVICESTREAM_STREAM_ID = {0x11bd5120, 0xd124, 0x446b, {0x88, 0xe6, 0x17, 0x06, 0x02, 0x57, 0xff, 0xf9}};
static const GUID PNT_DEVICESTREAM_FRAMESERVER_SHARED = {0x1cb378e9, 0xb279, 0x41d4, {0xaf, 0x97, 0x34, 0xa2, 0x43, 0xe6, 0x83, 0x20}};
static const GUID PNT_PINNAME_VIDEO_CAPTURE = {0xFB6C4281, 0x0353, 0x11d1, {0x90, 0x5F, 0x00, 0x00, 0xC0, 0xCC, 0x16, 0xBA}};

// The frame our source offers Windows: 720p NV12 at 30 fps.
constexpr UINT32 kFrameWidth = 1280, kFrameHeight = 720;
constexpr UINT32 kFrameBytes = kFrameWidth * kFrameHeight * 3 / 2;
constexpr UINT32 kFrameRate = 30;
