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
static const GUID PNT_DEVICESTREAM_ATTRIBUTE_FRAMESOURCE_TYPES = {0x17145FD1, 0x1B2B, 0x423C, {0x80, 0x01, 0x2B, 0x68, 0x33, 0xED, 0x35, 0x88}};
static const GUID PNT_PINNAME_VIDEO_CAPTURE = {0xFB6C4281, 0x0353, 0x11d1, {0x90, 0x5F, 0x00, 0x00, 0xC0, 0xCC, 0x16, 0xBA}};

// The frame server drops a virtual camera source that does not publish sensor profiles.
static const GUID PNT_DEVICEMFT_SENSORPROFILE_COLLECTION = {0x36EBDC44, 0xB12C, 0x441B, {0x89, 0xF4, 0x08, 0xB2, 0xF4, 0x1A, 0x9C, 0xFC}};
// From mfvirtualcamera.h: tells the frame server this object is an activator holding the source.
static const GUID PNT_MF_VIRTUALCAMERA_PROVIDE_ASSOCIATED_CAMERA_SOURCES = {0xF0273718, 0x4A4D, 0x4AC5, {0xA1, 0x5D, 0x30, 0x5E, 0xB5, 0xE9, 0x06, 0x67}};
static const GUID PNT_KSCAMERAPROFILE_LEGACY = {0xB4894D81, 0x62B7, 0x4EEC, {0x87, 0x40, 0x80, 0x65, 0x8C, 0x4A, 0x9D, 0x3E}};
static const GUID PNT_KSCAMERAPROFILE_HIGHFRAMERATE = {0x566E6113, 0x8C35, 0x48E7, {0xB8, 0x9F, 0xD2, 0x3F, 0xDC, 0x12, 0x19, 0xDC}};
constexpr UINT32 PNT_FRAMESOURCE_TYPES_COLOR = 0x0001;

// Sensor profile interfaces from mfidl.h (Windows 10 1809+), not in the headers here. The
// functions that make them live in mfsensorgroup.dll and are looked up at run time.
typedef struct {
    GUID Type;
    UINT32 Index;
    UINT32 Unused;
} SENSORPROFILEID;

MIDL_INTERFACE("22F765D1-8DAB-4107-846D-56BAF72215E7")
IMFSensorProfile : public IUnknown {
public:
    virtual HRESULT STDMETHODCALLTYPE GetProfileId(SENSORPROFILEID* id) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddProfileFilter(UINT32 stream_id, LPCWSTR filter) = 0;
    virtual HRESULT STDMETHODCALLTYPE IsMediaTypeSupported(UINT32 stream_id, IMFMediaType* type, WINBOOL* supported) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddBlockedControl(LPCWSTR control) = 0;
};
__CRT_UUID_DECL(IMFSensorProfile, 0x22F765D1, 0x8DAB, 0x4107, 0x84, 0x6D, 0x56, 0xBA, 0xF7, 0x22, 0x15, 0xE7)

MIDL_INTERFACE("C95EA55B-0187-48BE-9353-8D2507662351")
IMFSensorProfileCollection : public IUnknown {
public:
    virtual DWORD STDMETHODCALLTYPE GetProfileCount() = 0;
    virtual HRESULT STDMETHODCALLTYPE GetProfile(DWORD index, IMFSensorProfile** profile) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddProfile(IMFSensorProfile* profile) = 0;
    virtual HRESULT STDMETHODCALLTYPE FindProfile(SENSORPROFILEID* id, IMFSensorProfile** profile) = 0;
    virtual void STDMETHODCALLTYPE RemoveProfileByIndex(DWORD index) = 0;
    virtual void STDMETHODCALLTYPE RemoveProfile(SENSORPROFILEID* id) = 0;
};
__CRT_UUID_DECL(IMFSensorProfileCollection, 0xC95EA55B, 0x0187, 0x48BE, 0x93, 0x53, 0x8D, 0x25, 0x07, 0x66, 0x23, 0x51)

// Extended camera controls (ksmedia.h): torch and flash of the phone camera.
static const GUID PNT_KSPROPERTYSETID_ExtendedCameraControl = {0x1CB79112, 0xC0D2, 0x4213, {0x9C, 0xA6, 0xCD, 0x4F, 0xDB, 0x92, 0x79, 0x72}};
constexpr ULONG PNT_KSPROPERTY_CAMERACONTROL_EXTENDED_TORCHMODE = 8;
constexpr ULONG PNT_KSPROPERTY_CAMERACONTROL_EXTENDED_FLASHMODE = 9;
constexpr ULONG PNT_KSCAMERA_EXTENDEDPROP_FILTERSCOPE = 0xFFFFFFFFu;
constexpr ULONGLONG PNT_KSCAMERA_EXTENDEDPROP_VIDEOTORCH_OFF = 0;
constexpr ULONGLONG PNT_KSCAMERA_EXTENDEDPROP_VIDEOTORCH_ON = 1;
constexpr ULONGLONG PNT_KSCAMERA_EXTENDEDPROP_VIDEOTORCH_ON_ADJUSTABLEPOWER = 2;
constexpr ULONGLONG PNT_KSCAMERA_EXTENDEDPROP_FLASH_OFF = 0;
constexpr ULONGLONG PNT_KSCAMERA_EXTENDEDPROP_FLASH_ON = 1;
constexpr ULONGLONG PNT_KSCAMERA_EXTENDEDPROP_FLASH_ON_ADJUSTABLEPOWER = 2;
constexpr ULONGLONG PNT_KSCAMERA_EXTENDEDPROP_FLASH_AUTO = 4;

struct PntExtendedPropHeader {
    ULONG Version;
    ULONG PinId;
    ULONG Size;
    ULONG Result;
    ULONGLONG Flags;
    ULONGLONG Capability;
};
struct PntExtendedPropValue {
    union {
        double dbl;
        ULONGLONG ull;
        ULONG ul;
        LONG l;
    } Value;
};
struct PntExtendedProp {
    PntExtendedPropHeader Header;
    PntExtendedPropValue Value;
};

// The frame our source offers Windows: 720p NV12 at 30 fps.
constexpr UINT32 kFrameWidth = 1280, kFrameHeight = 720;
constexpr UINT32 kFrameBytes = kFrameWidth * kFrameHeight * 3 / 2;
constexpr UINT32 kFrameRate = 30;
