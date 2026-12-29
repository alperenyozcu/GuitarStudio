package guitarstudio.media;

import static guitarstudio.i18n.Lang.tr;

import java.io.IOException;

import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;

/**
 * Small toolkit for Windows Media Foundation, used for audio decoding (MP3...), the camera and
 * MP4 writing. Media Foundation ships with Windows 10/11, so no extra library is needed.
 *
 * Media Foundation is a COM API: every object is a pointer to a table of function pointers
 * (the "vtable"). {@link #call} calls the function at a given position in that table; the
 * positions come from the Windows SDK headers (mfobjects.h, mfidl.h, mfreadwrite.h).
 * Every object we get must be given back with {@link #release}.
 */
public final class Com {

    private Com() {}

    public interface Mfplat extends Library {
        Mfplat INSTANCE = Native.load("mfplat", Mfplat.class);
        int MFStartup(int version, int flags);
        int MFCreateMediaType(PointerByReference type);
        int MFCreateAttributes(PointerByReference attributes, int initialSize);
        int MFCreateMemoryBuffer(int maxLength, PointerByReference buffer);
        int MFCreateSample(PointerByReference sample);
    }

    public interface Mfreadwrite extends Library {
        Mfreadwrite INSTANCE = Native.load("mfreadwrite", Mfreadwrite.class);
        int MFCreateSourceReaderFromURL(WString url, Pointer attributes, PointerByReference reader);
        int MFCreateSourceReaderFromMediaSource(Pointer source, Pointer attributes, PointerByReference reader);
        int MFCreateSinkWriterFromURL(WString url, Pointer byteStream, Pointer attributes, PointerByReference writer);
    }

    public interface Mf extends Library {
        Mf INSTANCE = Native.load("mf", Mf.class);
        int MFEnumDeviceSources(Pointer attributes, PointerByReference activates, IntByReference count);
    }

    // ---- vtable positions. 0-2 are IUnknown (QueryInterface, AddRef, Release) ----
    public static final int RELEASE = 2;
    // IMFAttributes (also the start of IMFMediaType, IMFSample, IMFActivate)
    public static final int ATTR_GET_UINT32 = 7, ATTR_GET_UINT64 = 8, ATTR_GET_ALLOCATED_STRING = 13;
    public static final int ATTR_SET_UINT32 = 21, ATTR_SET_UINT64 = 22, ATTR_SET_GUID = 24, ATTR_COPY_ALL = 32;
    // IMFSourceReader
    public static final int READER_SET_STREAM_SELECTION = 4, READER_GET_NATIVE_TYPE = 5, READER_GET_CURRENT_TYPE = 6;
    public static final int READER_SET_CURRENT_TYPE = 7, READER_SET_CURRENT_POSITION = 8, READER_READ_SAMPLE = 9;
    // IMFSample
    public static final int SAMPLE_SET_TIME = 36, SAMPLE_GET_DURATION = 37, SAMPLE_SET_DURATION = 38, SAMPLE_TO_CONTIGUOUS_BUFFER = 41, SAMPLE_ADD_BUFFER = 42;
    // IMFMediaBuffer
    public static final int BUFFER_LOCK = 3, BUFFER_UNLOCK = 4, BUFFER_SET_CURRENT_LENGTH = 6;
    // IMFActivate
    public static final int ACTIVATE_OBJECT = 33, ACTIVATE_SHUTDOWN = 34;
    // IMFSinkWriter
    public static final int WRITER_ADD_STREAM = 3, WRITER_SET_INPUT_TYPE = 4, WRITER_BEGIN = 5, WRITER_WRITE_SAMPLE = 6;
    public static final int WRITER_FINALIZE = 11;

    // ---- source reader constants ----
    public static final int FIRST_VIDEO_STREAM = 0xFFFFFFFC, FIRST_AUDIO_STREAM = 0xFFFFFFFD, ALL_STREAMS = 0xFFFFFFFE;
    public static final int READ_ERROR = 0x1, READ_END_OF_STREAM = 0x2;
    public static final int MF_E_NO_MORE_TYPES = 0xC00D36B9;

    // ---- attribute keys ----
    public static final GUID MT_MAJOR_TYPE = new GUID("{48eba18e-f8c9-4687-bf11-0a74c9f96a8f}");
    public static final GUID MT_SUBTYPE = new GUID("{f7e34c9a-42e8-4714-b74b-cb29d72c35e5}");
    public static final GUID MT_AUDIO_NUM_CHANNELS = new GUID("{37e48bf5-645e-4c5b-89de-ada9e29b696a}");
    public static final GUID MT_AUDIO_SAMPLES_PER_SECOND = new GUID("{5faeeae7-0290-4c31-9e8a-c534f68d9dba}");
    public static final GUID MT_AUDIO_BITS_PER_SAMPLE = new GUID("{f2deb57f-40fa-4764-aa33-ed4f2d1ff669}");
    public static final GUID MT_AUDIO_BLOCK_ALIGNMENT = new GUID("{322de230-9eeb-43bd-ab7a-ff412251541d}");
    public static final GUID MT_AUDIO_AVG_BYTES_PER_SECOND = new GUID("{1aab75c8-cfef-451c-ab95-ac034b8e1731}");
    public static final GUID MT_FRAME_SIZE = new GUID("{1652c33d-d6b2-4012-b834-72030849a37d}");
    public static final GUID MT_FRAME_RATE = new GUID("{c459a2e8-3d2c-4e44-b132-fee5156c7bb0}");
    public static final GUID MT_PIXEL_ASPECT_RATIO = new GUID("{c6376a1e-8d0a-4027-be45-6d9a0ad39bb6}");
    public static final GUID MT_INTERLACE_MODE = new GUID("{e2724bb8-e676-4806-b4b2-a8d6efb44ccd}");
    public static final GUID MT_AVG_BITRATE = new GUID("{20332624-fb0d-4d9e-bd0d-cbf6786c102e}");
    public static final GUID MT_DEFAULT_STRIDE = new GUID("{644b4e48-1e02-4516-b0eb-c01ca9d49ac6}");
    public static final GUID SOURCE_READER_ENABLE_ADVANCED_VIDEO_PROCESSING = new GUID("{0f81da2c-b537-4672-a8b2-a681b17307a3}");
    public static final GUID READWRITE_ENABLE_HARDWARE_TRANSFORMS = new GUID("{a634a91c-822b-41b9-a494-4de4643612b0}");
    public static final GUID DEVSOURCE_SOURCE_TYPE = new GUID("{c60ac5fe-252a-478f-a0ef-bc8fa5f7cad3}");
    public static final GUID DEVSOURCE_SOURCE_TYPE_VIDCAP = new GUID("{8ac3587a-4ae7-42d8-99e0-0a6013eef90f}");
    public static final GUID DEVSOURCE_FRIENDLY_NAME = new GUID("{60d0e559-52f8-4fa2-bbce-acdb34a8ec01}");
    public static final GUID IID_IMFMediaSource = new GUID("{279a808d-aec7-40c8-9c6b-a6b492c78a66}");

    // ---- media types ----
    public static final GUID MEDIA_TYPE_AUDIO = new GUID("{73647561-0000-0010-8000-00AA00389B71}");
    public static final GUID MEDIA_TYPE_VIDEO = new GUID("{73646976-0000-0010-8000-00AA00389B71}");
    public static final GUID AUDIO_FORMAT_PCM = new GUID("{00000001-0000-0010-8000-00AA00389B71}");
    public static final GUID AUDIO_FORMAT_FLOAT = new GUID("{00000003-0000-0010-8000-00AA00389B71}");
    public static final GUID AUDIO_FORMAT_AAC = new GUID("{00001610-0000-0010-8000-00AA00389B71}");
    public static final GUID VIDEO_FORMAT_RGB32 = new GUID("{00000016-0000-0010-8000-00AA00389B71}");
    public static final GUID VIDEO_FORMAT_H264 = new GUID("{34363248-0000-0010-8000-00AA00389B71}");

    private static boolean started;

    /** Call before using Media Foundation on a thread. Safe to call many times. */
    public static synchronized void startup() throws IOException {
        Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_MULTITHREADED); // fails harmlessly if already done
        if (!started) {
            check(Mfplat.INSTANCE.MFStartup(0x00020070, 0), tr("Media Foundation başlatılamadı"));
            started = true;
        }
    }

    /** Calls function number index of a COM object's vtable; the object itself is the first argument. */
    public static int call(Pointer obj, int index, Object... args) {
        Pointer vtable = obj.getPointer(0);
        Function f = Function.getFunction(vtable.getPointer((long) index * Native.POINTER_SIZE));
        Object[] all = new Object[args.length + 1];
        all[0] = obj;
        System.arraycopy(args, 0, all, 1, args.length);
        return f.invokeInt(all);
    }

    public static void release(Pointer obj) {
        if (obj != null) call(obj, RELEASE);
    }

    public static void check(int hr, String what) throws IOException {
        if (hr < 0) throw new IOException(what + String.format(tr(" (hata 0x%08X)"), hr));
    }

    /** A new, empty media type / attribute store. */
    public static Pointer newMediaType() throws IOException {
        PointerByReference ref = new PointerByReference();
        check(Mfplat.INSTANCE.MFCreateMediaType(ref), "MFCreateMediaType");
        return ref.getValue();
    }

    public static Pointer newAttributes() throws IOException {
        PointerByReference ref = new PointerByReference();
        check(Mfplat.INSTANCE.MFCreateAttributes(ref, 4), "MFCreateAttributes");
        return ref.getValue();
    }

    public static void setGuid(Pointer attrs, GUID key, GUID value) throws IOException {
        check(call(attrs, ATTR_SET_GUID, key, value), "SetGUID");
    }

    public static void setInt(Pointer attrs, GUID key, int value) throws IOException {
        check(call(attrs, ATTR_SET_UINT32, key, value), "SetUINT32");
    }

    /** Two 32-bit numbers packed in one attribute, like frame size (width, height) or rate (num, den). */
    public static void setPair(Pointer attrs, GUID key, int high, int low) throws IOException {
        check(call(attrs, ATTR_SET_UINT64, key, ((long) high << 32) | (low & 0xffffffffL)), "SetUINT64");
    }

    /** Returns fallback when the attribute is missing. */
    public static int getInt(Pointer attrs, GUID key, int fallback) {
        IntByReference v = new IntByReference();
        return call(attrs, ATTR_GET_UINT32, key, v) < 0 ? fallback : v.getValue();
    }

    /** {high, low} of a packed attribute, or null when it is missing. */
    public static int[] getPair(Pointer attrs, GUID key) {
        LongByReference v = new LongByReference();
        if (call(attrs, ATTR_GET_UINT64, key, v) < 0) return null;
        return new int[]{(int) (v.getValue() >>> 32), (int) v.getValue()};
    }

    public static String getString(Pointer attrs, GUID key) {
        PointerByReference s = new PointerByReference();
        IntByReference len = new IntByReference();
        if (call(attrs, ATTR_GET_ALLOCATED_STRING, key, s, len) < 0) return null;
        String out = s.getValue().getWideString(0);
        Ole32.INSTANCE.CoTaskMemFree(s.getValue());
        return out;
    }
}
