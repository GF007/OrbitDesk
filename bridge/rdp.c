#include <jni.h>
#include <android/bitmap.h>
#include <openssl/crypto.h>

#include <freerdp/client.h>
#include <freerdp/addin.h>
#include <freerdp/channels/channels.h>
#include <freerdp/channels/drdynvc.h>
#include <freerdp/client/cmdline.h>
#include <freerdp/channels/disp.h>
#include <freerdp/client/channels.h>
#include <freerdp/client/disp.h>
#include <freerdp/codec/color.h>
#include <freerdp/freerdp.h>
#include <freerdp/gdi/gdi.h>
#include <freerdp/input.h>
#include <freerdp/settings.h>

#include <winpr/synch.h>
#include <winpr/collections.h>

#include <limits.h>
#include <pthread.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>


#define BRIDGE_INPUT_QUEUE_CAPACITY 4096U
#define BRIDGE_FRAME_INTERVAL_NS 33333333ULL
#define BRIDGE_MAX_BITMAP_PIXELS 8294400ULL
#define BRIDGE_MAX_MONITORS 3U
#define BRIDGE_MAX_DISPLAY_DIMENSION 8192U
#define BRIDGE_DEVICE_SCALE_FACTOR 100U

#define BRIDGE_ERR_BUSY (-1001)
#define BRIDGE_ERR_BAD_ARGUMENT (-1002)
#define BRIDGE_ERR_JNI (-1003)
#define BRIDGE_ERR_ALLOC (-1004)
#define BRIDGE_ERR_CONTEXT (-1005)
#define BRIDGE_ERR_SETTINGS (-1006)
#define BRIDGE_ERR_WAIT (-1007)
#define BRIDGE_ERR_RENDER (-1008)
#define BRIDGE_ERR_CLIENT (-1009)
#define BRIDGE_ERR_INPUT (-1010)

typedef enum
{
	BRIDGE_INPUT_POINTER = 1,
	BRIDGE_INPUT_KEY = 2,
	BRIDGE_INPUT_UNICODE = 3
} bridge_input_type;

typedef struct
{
	bridge_input_type type;
	INT32 a;
	INT32 b;
	INT32 c;
	BOOL down;
} bridge_input_event;

typedef struct bridge_session bridge_session;

typedef struct
{
	rdpClientContext common;
	bridge_session* session;
} bridge_context;

struct bridge_session
{
	rdpContext* context;
	HANDLE wake_event;

	JNIEnv* env;
	jobject owner;
	jmethodID on_frame;
	jmethodID on_certificate;
	jmethodID on_connected;
	jmethodID on_monitors;
	jmethodID on_display_ready;
	jobject bitmap;
	UINT32 bitmap_width;
	UINT32 bitmap_height;
	UINT32 desktop_scale;

#if defined(CHANNEL_DISP_CLIENT)
	DispClientContext* disp;
	UINT32 display_max_monitors;
	UINT64 display_max_pixels;
	BOOL display_ready;
	BOOL display_ready_pending;
	BOOL resize_pending;
	UINT32 resize_width;
	UINT32 resize_height;
	UINT32 resize_screens;
#endif

	BOOL client_started;
	BOOL stop_requested;
	INT32 custom_error;

	bridge_input_event input_queue[BRIDGE_INPUT_QUEUE_CAPACITY];
	UINT32 input_head;
	UINT32 input_count;
	BOOL input_overflow;
	BOOL key_down[512];

	BOOL frame_pending;
	UINT32 frame_left;
	UINT32 frame_top;
	UINT32 frame_right;
	UINT32 frame_bottom;
	UINT64 next_frame_ns;
};

static pthread_mutex_t g_session_mutex = PTHREAD_MUTEX_INITIALIZER;
static bridge_session* g_session = NULL;

static UINT64 bridge_now_ns(void)
{
	struct timespec ts;

	if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0)
		return 0;

	return ((UINT64)ts.tv_sec * 1000000000ULL) + (UINT64)ts.tv_nsec;
}

static void bridge_clear_java_exception(JNIEnv* env)
{
	if (env && (*env)->ExceptionCheck(env))
		(*env)->ExceptionClear(env);
}

static BOOL bridge_dimensions_valid(UINT32 width, UINT32 height)
{
	if (width == 0 || height == 0)
		return FALSE;

	if ((UINT64)width * (UINT64)height > BRIDGE_MAX_BITMAP_PIXELS)
		return FALSE;

	return TRUE;
}

static UINT32 bridge_normalize_screens(jint screens)
{
	return screens >= 1 && screens <= (jint)BRIDGE_MAX_MONITORS ? (UINT32)screens : 1U;
}

static BOOL bridge_desktop_scale_valid(UINT32 scale)
{
	switch (scale)
	{
		case 0:
		case 100:
		case 125:
		case 150:
		case 175:
		case 200:
		case 225:
		case 250:
		case 275:
		case 300:
		case 350:
		case 400:
		case 450:
		case 500:
			return TRUE;
		default:
			return FALSE;
	}
}

static UINT32 bridge_physical_dimension(UINT32 pixels)
{
	return (UINT32)(((UINT64)pixels * 254U) / 960U);
}

static BOOL bridge_display_dimensions_valid(UINT32 width, UINT32 height, UINT32 screens,
	                                           UINT32* total_width)
{
	UINT64 span;

	if (!total_width || width == 0 || height == 0 || screens == 0 || screens > BRIDGE_MAX_MONITORS)
		return FALSE;

	span = (UINT64)width * (UINT64)screens;
	if (width > BRIDGE_MAX_DISPLAY_DIMENSION || height > BRIDGE_MAX_DISPLAY_DIMENSION ||
	    span > BRIDGE_MAX_DISPLAY_DIMENSION || span > UINT32_MAX)
		return FALSE;

	*total_width = (UINT32)span;
	return bridge_dimensions_valid(*total_width, height);
}

static BOOL bridge_set_monitor_layout(rdpSettings* settings, UINT32 width, UINT32 height,
	                                  UINT32 screens, UINT32 desktop_scale)
{
	rdpMonitor monitors[BRIDGE_MAX_MONITORS] = { 0 };
	UINT32 total_width;

	if (!settings || !bridge_desktop_scale_valid(desktop_scale) ||
	    !bridge_display_dimensions_valid(width, height, screens, &total_width))
		return FALSE;

	for (UINT32 i = 0; i < screens; i++)
	{
		monitors[i].x = (INT32)(i * width);
		monitors[i].y = 0;
		monitors[i].width = (INT32)width;
		monitors[i].height = (INT32)height;
		monitors[i].is_primary = (i == 0);
		monitors[i].orig_screen = i;
		monitors[i].attributes.physicalWidth = bridge_physical_dimension(width);
		monitors[i].attributes.physicalHeight = bridge_physical_dimension(height);
		monitors[i].attributes.desktopScaleFactor = desktop_scale;
		monitors[i].attributes.deviceScaleFactor = BRIDGE_DEVICE_SCALE_FACTOR;
	}

	return freerdp_settings_set_bool(settings, FreeRDP_UseMultimon, screens > 1) &&
	       freerdp_settings_set_uint32(settings, FreeRDP_MonitorCount, screens) &&
	       freerdp_settings_set_monitor_def_array_sorted(settings, monitors, screens);
}

static void bridge_set_error(bridge_session* session, INT32 error)
{
	if (session && session->custom_error == 0)
		session->custom_error = error;
}

static BOOL bridge_session_is_owner(JNIEnv* env, bridge_session* session, jobject owner)
{
	if (!env || !session || !session->owner || !owner)
		return FALSE;

	return (*env)->IsSameObject(env, session->owner, owner) == JNI_TRUE;
}

static BOOL bridge_should_stop(bridge_session* session)
{
	BOOL stop = FALSE;

	pthread_mutex_lock(&g_session_mutex);
	if (session)
		stop = session->stop_requested;
	pthread_mutex_unlock(&g_session_mutex);

	return stop;
}

static void bridge_request_stop(bridge_session* session)
{
	if (!session)
		return;

	pthread_mutex_lock(&g_session_mutex);
	session->stop_requested = TRUE;
	if (session->context)
	{
		freerdp_set_last_error(session->context, FREERDP_ERROR_CONNECT_CANCELLED);
		(void)freerdp_abort_connect_context(session->context);
	}
	if (session->wake_event)
		(void)SetEvent(session->wake_event);
	pthread_mutex_unlock(&g_session_mutex);
}

static bridge_session* bridge_session_from_context(rdpContext* context)
{
	bridge_context* bridge = (bridge_context*)context;

	return bridge ? bridge->session : NULL;
}

static BOOL bridge_remote_monitors(rdpContext* context, UINT32 count,
	                               const MONITOR_DEF* monitors);

static void bridge_register_monitor_callback(rdpContext* context)
{
	if (context && context->update)
		context->update->RemoteMonitors = bridge_remote_monitors;
}

static void bridge_set_error(bridge_session* session, INT32 error);

#if defined(CHANNEL_DISP_CLIENT)
static UINT bridge_display_caps(DispClientContext* context, UINT32 max_monitors,
	                            UINT32 max_area_factor_a, UINT32 max_area_factor_b)
{
	bridge_session* session;

	if (!context)
		return CHANNEL_RC_OK;

	session = (bridge_session*)context->custom;
	if (!session)
		return CHANNEL_RC_OK;

	pthread_mutex_lock(&g_session_mutex);
	session->disp = context;
	session->display_max_monitors = max_monitors;
	/* MS-RDPEDISP: MaxNumMonitors * MaxMonitorAreaFactorA * MaxMonitorAreaFactorB.
	 * Clamp before the third multiply so an oversized capability cannot wrap. */
	const UINT64 partial = (UINT64)max_monitors * max_area_factor_a;
	session->display_max_pixels =
	    (partial > BRIDGE_MAX_BITMAP_PIXELS ? BRIDGE_MAX_BITMAP_PIXELS : partial) * max_area_factor_b;
	session->display_ready = session->display_max_pixels > 0;
	session->display_ready_pending = TRUE;
	if (session->wake_event)
		(void)SetEvent(session->wake_event);
	pthread_mutex_unlock(&g_session_mutex);
	return CHANNEL_RC_OK;
}

static void bridge_on_channel_connected(void* userdata, const ChannelConnectedEventArgs* event)
{
	rdpContext* context = (rdpContext*)userdata;
	bridge_session* session = bridge_session_from_context(context);
	DispClientContext* disp;

	if (!session || !event || !event->name ||
	    strcmp(event->name, DISP_DVC_CHANNEL_NAME) != 0 || !event->pInterface)
		return;

	disp = (DispClientContext*)event->pInterface;
	disp->custom = session;
	disp->DisplayControlCaps = bridge_display_caps;
	pthread_mutex_lock(&g_session_mutex);
	session->disp = disp;
	session->display_max_monitors = 0;
	session->display_ready = FALSE;
	pthread_mutex_unlock(&g_session_mutex);
}

static void bridge_on_channel_disconnected(void* userdata, const ChannelDisconnectedEventArgs* event)
{
	rdpContext* context = (rdpContext*)userdata;
	bridge_session* session = bridge_session_from_context(context);

	if (!session || !event || !event->name ||
	    strcmp(event->name, DISP_DVC_CHANNEL_NAME) != 0)
		return;

	pthread_mutex_lock(&g_session_mutex);
	session->disp = NULL;
	session->display_max_monitors = 0;
	session->display_max_pixels = 0;
	session->resize_pending = FALSE;
	session->display_ready = FALSE;
	session->display_ready_pending = TRUE;
	if (session->wake_event)
		(void)SetEvent(session->wake_event);
	pthread_mutex_unlock(&g_session_mutex);
}

static BOOL bridge_process_display_status(bridge_session* session)
{
	BOOL pending;
	BOOL ready;

	if (!session || !session->env || !session->owner || !session->on_display_ready)
		return FALSE;

	pthread_mutex_lock(&g_session_mutex);
	pending = session->display_ready_pending;
	ready = session->display_ready;
	session->display_ready_pending = FALSE;
	pthread_mutex_unlock(&g_session_mutex);
	if (!pending)
		return TRUE;

	(*session->env)->CallVoidMethod(session->env, session->owner, session->on_display_ready,
	                              ready ? JNI_TRUE : JNI_FALSE);
	if ((*session->env)->ExceptionCheck(session->env))
	{
		bridge_clear_java_exception(session->env);
		bridge_set_error(session, BRIDGE_ERR_JNI);
		return FALSE;
	}
	return TRUE;
}

static BOOL bridge_process_resize(bridge_session* session)
{
	DispClientContext* disp;
	DISPLAY_CONTROL_MONITOR_LAYOUT layouts[BRIDGE_MAX_MONITORS] = { 0 };
	UINT32 width;
	UINT32 height;
	UINT32 screens;
	UINT32 desktop_scale;
	UINT32 total_width;

	if (!session)
		return FALSE;

	pthread_mutex_lock(&g_session_mutex);
	if (!session->resize_pending)
	{
		pthread_mutex_unlock(&g_session_mutex);
		return TRUE;
	}
	session->resize_pending = FALSE;
	disp = session->disp;
	width = session->resize_width;
	height = session->resize_height;
	screens = session->resize_screens;
	desktop_scale = session->desktop_scale;
	pthread_mutex_unlock(&g_session_mutex);

	if (!disp || !disp->SendMonitorLayout ||
	    !bridge_display_dimensions_valid(width, height, screens, &total_width))
		return TRUE;

	for (UINT32 index = 0; index < screens; index++)
	{
		DISPLAY_CONTROL_MONITOR_LAYOUT* layout = &layouts[index];
		layout->Flags = (index == 0) ? DISPLAY_CONTROL_MONITOR_PRIMARY : 0;
		layout->Left = (INT32)(index * width);
		layout->Top = 0;
		layout->Width = width;
		layout->Height = height;
		layout->PhysicalWidth = bridge_physical_dimension(width);
		layout->PhysicalHeight = bridge_physical_dimension(height);
		layout->Orientation = 0;
		layout->DesktopScaleFactor = desktop_scale;
		layout->DeviceScaleFactor = BRIDGE_DEVICE_SCALE_FACTOR;
	}

	if (disp->SendMonitorLayout(disp, screens, layouts) != CHANNEL_RC_OK)
	{
		pthread_mutex_lock(&g_session_mutex);
		session->display_ready = FALSE;
		session->display_ready_pending = TRUE;
		pthread_mutex_unlock(&g_session_mutex);
		return bridge_process_display_status(session);
	}
	return TRUE;
}

static BOOL bridge_queue_resize(JNIEnv* env, jobject owner, UINT32 width, UINT32 height,
	                            UINT32 screens)
{
	bridge_session* session;
	UINT32 total_width;
	BOOL accepted = FALSE;

	if (!env || !owner || !bridge_display_dimensions_valid(width, height, screens, &total_width))
		return FALSE;

	pthread_mutex_lock(&g_session_mutex);
	session = g_session;
	if (session && bridge_session_is_owner(env, session, owner) && session->disp &&
	    session->display_ready && session->display_max_monitors >= screens &&
	    (UINT64)total_width * height <= session->display_max_pixels &&
	    !session->stop_requested && !session->resize_pending &&
	    session->context && session->wake_event)
	{
		session->resize_width = width;
		session->resize_height = height;
		session->resize_screens = screens;
		session->resize_pending = TRUE;
		(void)SetEvent(session->wake_event);
		accepted = TRUE;
	}
	pthread_mutex_unlock(&g_session_mutex);
	return accepted;
}
#endif

static BOOL bridge_create_bitmap(JNIEnv* env, UINT32 width, UINT32 height, jobject* result)
{
	jclass bitmap_class = NULL;
	jclass config_class = NULL;
	jfieldID argb_field = NULL;
	jmethodID create_bitmap = NULL;
	jobject argb_config = NULL;
	jobject local_bitmap = NULL;
	AndroidBitmapInfo info;

	if (!env || !result || !bridge_dimensions_valid(width, height))
		return FALSE;

	bitmap_class = (*env)->FindClass(env, "android/graphics/Bitmap");
	config_class = (*env)->FindClass(env, "android/graphics/Bitmap$Config");
	if (!bitmap_class || !config_class)
		goto fail;

	create_bitmap = (*env)->GetStaticMethodID(
	    env, bitmap_class, "createBitmap",
	    "(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;");
	argb_field = (*env)->GetStaticFieldID(env, config_class, "ARGB_8888",
	                                      "Landroid/graphics/Bitmap$Config;");
	if (!create_bitmap || !argb_field)
		goto fail;

	argb_config = (*env)->GetStaticObjectField(env, config_class, argb_field);
	if (!argb_config)
		goto fail;

	local_bitmap = (*env)->CallStaticObjectMethod(env, bitmap_class, create_bitmap, (jint)width,
	                                             (jint)height, argb_config);
	if (!local_bitmap || (*env)->ExceptionCheck(env))
		goto fail;

	if (AndroidBitmap_getInfo(env, local_bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
	    info.width != width || info.height != height || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888)
		goto fail;

	*result = local_bitmap;
	local_bitmap = NULL;

	(*env)->DeleteLocalRef(env, argb_config);
	(*env)->DeleteLocalRef(env, config_class);
	(*env)->DeleteLocalRef(env, bitmap_class);
	return TRUE;

fail:
	bridge_clear_java_exception(env);
	if (local_bitmap)
		(*env)->DeleteLocalRef(env, local_bitmap);
	if (argb_config)
		(*env)->DeleteLocalRef(env, argb_config);
	if (config_class)
		(*env)->DeleteLocalRef(env, config_class);
	if (bitmap_class)
		(*env)->DeleteLocalRef(env, bitmap_class);
	return FALSE;
}

static BOOL bridge_replace_bitmap(bridge_session* session, UINT32 width, UINT32 height)
{
	jobject local_bitmap = NULL;
	jobject global_bitmap = NULL;

	if (!session || !session->env || !bridge_dimensions_valid(width, height))
		return FALSE;

	if (!bridge_create_bitmap(session->env, width, height, &local_bitmap))
		return FALSE;

	global_bitmap = (*session->env)->NewGlobalRef(session->env, local_bitmap);
	(*session->env)->DeleteLocalRef(session->env, local_bitmap);
	if (!global_bitmap)
	{
		bridge_clear_java_exception(session->env);
		return FALSE;
	}

	if (session->bitmap)
		(*session->env)->DeleteGlobalRef(session->env, session->bitmap);

	session->bitmap = global_bitmap;
	session->bitmap_width = width;
	session->bitmap_height = height;
	return TRUE;
}

static BOOL bridge_prepare_java(JNIEnv* env, bridge_session* session, jobject owner)
{
	jclass owner_class = NULL;

	if (!env || !session || !owner)
		return FALSE;

	session->owner = (*env)->NewGlobalRef(env, owner);
	if (!session->owner)
		return FALSE;

	owner_class = (*env)->GetObjectClass(env, owner);
	if (!owner_class)
		goto fail;

	session->on_frame = (*env)->GetMethodID(env, owner_class, "onFrame",
	                                        "(Landroid/graphics/Bitmap;IIII)V");
	session->on_certificate = (*env)->GetMethodID(
	    env, owner_class, "onCertificate",
	    "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z");
	session->on_connected = (*env)->GetMethodID(env, owner_class, "onConnected", "()V");
	session->on_monitors = (*env)->GetMethodID(env, owner_class, "onMonitors", "([I)V");
	session->on_display_ready = (*env)->GetMethodID(env, owner_class, "onDisplayReady", "(Z)V");
	if (!session->on_frame || !session->on_certificate || !session->on_connected ||
	    !session->on_monitors || !session->on_display_ready)
		goto fail;

	(*env)->DeleteLocalRef(env, owner_class);
	return TRUE;

fail:
	bridge_clear_java_exception(env);
	if (owner_class)
		(*env)->DeleteLocalRef(env, owner_class);
	return FALSE;
}

static BOOL bridge_queue_input_locked(bridge_session* session, const bridge_input_event* event)
{
	UINT32 index;

	if (!session || !event)
		return FALSE;

	if (session->stop_requested || session->input_overflow)
		return FALSE;

	if (event->type == BRIDGE_INPUT_POINTER && event->a == PTR_FLAGS_MOVE && session->input_count > 0)
	{
		index = (session->input_head + session->input_count - 1U) % BRIDGE_INPUT_QUEUE_CAPACITY;
		if (session->input_queue[index].type == BRIDGE_INPUT_POINTER &&
		    session->input_queue[index].a == PTR_FLAGS_MOVE)
		{
			session->input_queue[index] = *event;
			if (session->wake_event)
				(void)SetEvent(session->wake_event);
			return TRUE;
		}
		if (session->input_count >= BRIDGE_INPUT_QUEUE_CAPACITY - 64U)
			return FALSE;
	}
	if (session->input_count == BRIDGE_INPUT_QUEUE_CAPACITY)
	{
		session->input_overflow = TRUE;
		if (session->wake_event)
			(void)SetEvent(session->wake_event);
		return FALSE;
	}

	index = (session->input_head + session->input_count) % BRIDGE_INPUT_QUEUE_CAPACITY;
	session->input_queue[index] = *event;
	session->input_count++;
	if (session->wake_event)
		(void)SetEvent(session->wake_event);
	return TRUE;
}

static BOOL bridge_queue_input_for_owner(JNIEnv* env, jobject owner,
	                                     const bridge_input_event* event)
{
	BOOL queued = FALSE;

	pthread_mutex_lock(&g_session_mutex);
	if (g_session && bridge_session_is_owner(env, g_session, owner))
		queued = bridge_queue_input_locked(g_session, event);
	pthread_mutex_unlock(&g_session_mutex);
	return queued;
}

static BOOL bridge_pop_input(bridge_session* session, bridge_input_event* event)
{
	if (!session || !event)
		return FALSE;

	pthread_mutex_lock(&g_session_mutex);
	if (session->input_count == 0 || session->input_overflow)
	{
		pthread_mutex_unlock(&g_session_mutex);
		return FALSE;
	}

	*event = session->input_queue[session->input_head];
	session->input_head = (session->input_head + 1U) % BRIDGE_INPUT_QUEUE_CAPACITY;
	session->input_count--;
	pthread_mutex_unlock(&g_session_mutex);
	return TRUE;
}

static BOOL bridge_process_inputs(bridge_session* session)
{
	bridge_input_event event;
	rdpInput* input = session->context->input;
	BOOL success;

	while (bridge_pop_input(session, &event))
	{
		switch (event.type)
		{
			case BRIDGE_INPUT_POINTER:
				success = freerdp_input_send_mouse_event(input, (UINT16)event.a,
				                                          (UINT16)event.b, (UINT16)event.c);
				break;
			case BRIDGE_INPUT_KEY:
				success = freerdp_input_send_keyboard_event_ex(
				    input, event.down, session->key_down[event.a], (UINT32)event.a);
				session->key_down[event.a] = event.down;
				break;
			case BRIDGE_INPUT_UNICODE:
				success = freerdp_input_send_unicode_keyboard_event(
				    input, event.down ? 0 : KBD_FLAGS_RELEASE, (UINT16)event.a);
				break;
			default:
				return FALSE;
		}
		if (!success)
			return FALSE;
	}
	pthread_mutex_lock(&g_session_mutex);
	success = !session->input_overflow;
	pthread_mutex_unlock(&g_session_mutex);
	return success;
}

static void bridge_mark_frame(bridge_session* session, UINT32 left, UINT32 top, UINT32 right,
	                           UINT32 bottom)
{
	if (!session || right <= left || bottom <= top)
		return;

	if (!session->frame_pending)
	{
		session->frame_left = left;
		session->frame_top = top;
		session->frame_right = right;
		session->frame_bottom = bottom;
		session->frame_pending = TRUE;
		if (session->next_frame_ns == 0)
			session->next_frame_ns = bridge_now_ns();
		return;
	}

	if (left < session->frame_left)
		session->frame_left = left;
	if (top < session->frame_top)
		session->frame_top = top;
	if (right > session->frame_right)
		session->frame_right = right;
	if (bottom > session->frame_bottom)
		session->frame_bottom = bottom;
}

static BOOL bridge_flush_frame(bridge_session* session, BOOL force)
{
	AndroidBitmapInfo info;
	void* pixels = NULL;
	UINT64 now;
	UINT32 left;
	UINT32 top;
	UINT32 right;
	UINT32 bottom;
	BOOL copied;
	int bitmap_result;

	if (!session || !session->frame_pending)
		return TRUE;

	now = bridge_now_ns();
	if (!force && session->next_frame_ns != 0 && now < session->next_frame_ns)
		return TRUE;

	if (!session->context || !session->context->gdi || !session->context->gdi->primary_buffer ||
	    !session->bitmap)
	{
		bridge_set_error(session, BRIDGE_ERR_RENDER);
		bridge_request_stop(session);
		return FALSE;
	}

	left = session->frame_left;
	top = session->frame_top;
	right = session->frame_right;
	bottom = session->frame_bottom;
	if (right <= left || bottom <= top || right > (UINT32)session->context->gdi->width ||
	    bottom > (UINT32)session->context->gdi->height || right > session->bitmap_width ||
	    bottom > session->bitmap_height)
	{
		bridge_set_error(session, BRIDGE_ERR_RENDER);
		bridge_request_stop(session);
		return FALSE;
	}

	bitmap_result = AndroidBitmap_getInfo(session->env, session->bitmap, &info);
	if (bitmap_result != ANDROID_BITMAP_RESULT_SUCCESS ||
	    info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || info.width < right || info.height < bottom)
	{
		bridge_clear_java_exception(session->env);
		bridge_set_error(session, BRIDGE_ERR_RENDER);
		bridge_request_stop(session);
		return FALSE;
	}

	bitmap_result = AndroidBitmap_lockPixels(session->env, session->bitmap, &pixels);
	if (bitmap_result != ANDROID_BITMAP_RESULT_SUCCESS || !pixels)
	{
		bridge_clear_java_exception(session->env);
		bridge_set_error(session, BRIDGE_ERR_RENDER);
		bridge_request_stop(session);
		return FALSE;
	}

	copied = freerdp_image_copy(
	    (BYTE*)pixels, PIXEL_FORMAT_RGBX32, info.stride, left, top, right - left, bottom - top,
	    session->context->gdi->primary_buffer, session->context->gdi->dstFormat,
	    session->context->gdi->stride, left, top, &session->context->gdi->palette,
	    FREERDP_FLIP_NONE);
	(void)AndroidBitmap_unlockPixels(session->env, session->bitmap);
	if (!copied)
	{
		bridge_clear_java_exception(session->env);
		bridge_set_error(session, BRIDGE_ERR_RENDER);
		bridge_request_stop(session);
		return FALSE;
	}

	(*session->env)->CallVoidMethod(session->env, session->owner, session->on_frame,
	                              session->bitmap, (jint)left, (jint)top, (jint)right, (jint)bottom);
	if ((*session->env)->ExceptionCheck(session->env))
	{
		bridge_clear_java_exception(session->env);
		bridge_set_error(session, BRIDGE_ERR_JNI);
		bridge_request_stop(session);
		return FALSE;
	}

	session->frame_pending = FALSE;
	session->next_frame_ns = bridge_now_ns() + BRIDGE_FRAME_INTERVAL_NS;
	return TRUE;
}

static BOOL bridge_begin_paint(rdpContext* context)
{
	(void)context;
	return TRUE;
}

static BOOL bridge_end_paint(rdpContext* context)
{
	bridge_session* session = bridge_session_from_context(context);
	rdpGdi* gdi;
	HGDI_WND window;
	HGDI_RGN invalid;
	INT32 count;
	UINT32 left;
	UINT32 top;
	UINT32 right;
	UINT32 bottom;

	if (!session || !context || !context->gdi || !context->gdi->primary ||
	    !context->gdi->primary->hdc || !context->gdi->primary->hdc->hwnd)
		return FALSE;

	gdi = context->gdi;
	window = gdi->primary->hdc->hwnd;
	count = window->ninvalid;
	invalid = window->cinvalid;
	if (count < 1)
		return TRUE;
	if (!invalid)
		return FALSE;

	left = (UINT32)((invalid[0].x < 0) ? 0 : invalid[0].x);
	top = (UINT32)((invalid[0].y < 0) ? 0 : invalid[0].y);
	right = (UINT32)((invalid[0].x + invalid[0].w < 0) ? 0 : invalid[0].x + invalid[0].w);
	bottom = (UINT32)((invalid[0].y + invalid[0].h < 0) ? 0 : invalid[0].y + invalid[0].h);
	for (INT32 index = 1; index < count; index++)
	{
		const INT32 x2 = invalid[index].x + invalid[index].w;
		const INT32 y2 = invalid[index].y + invalid[index].h;
		if (invalid[index].x >= 0 && (UINT32)invalid[index].x < left)
			left = (UINT32)invalid[index].x;
		if (invalid[index].y >= 0 && (UINT32)invalid[index].y < top)
			top = (UINT32)invalid[index].y;
		if (x2 > 0 && (UINT32)x2 > right)
			right = (UINT32)x2;
		if (y2 > 0 && (UINT32)y2 > bottom)
			bottom = (UINT32)y2;
	}

	if (right > (UINT32)gdi->width)
		right = (UINT32)gdi->width;
	if (bottom > (UINT32)gdi->height)
		bottom = (UINT32)gdi->height;
	bridge_mark_frame(session, left, top, right, bottom);

	if (window->invalid)
		window->invalid->null = TRUE;
	window->ninvalid = 0;

	return bridge_flush_frame(session, FALSE);
}

static BOOL bridge_desktop_resize(rdpContext* context)
{
	bridge_session* session = bridge_session_from_context(context);
	UINT32 width;
	UINT32 height;

	if (!session || !context || !context->settings)
		return FALSE;

	width = freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopWidth);
	height = freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopHeight);
	if (!bridge_dimensions_valid(width, height))
	{
		bridge_set_error(session, BRIDGE_ERR_RENDER);
		return FALSE;
	}

	if (context->gdi && !gdi_resize(context->gdi, width, height))
	{
		bridge_set_error(session, BRIDGE_ERR_RENDER);
		return FALSE;
	}
	if (!bridge_replace_bitmap(session, width, height))
	{
		bridge_set_error(session, BRIDGE_ERR_RENDER);
		return FALSE;
	}

	bridge_mark_frame(session, 0, 0, width, height);
	return TRUE;
}

static BOOL bridge_remote_monitors(rdpContext* context, UINT32 count, const MONITOR_DEF* monitors)
{
	bridge_session* session = bridge_session_from_context(context);
	jint* rectangles = NULL;
	jintArray array = NULL;
	jsize length;

	if (count > BRIDGE_MAX_MONITORS)
		return TRUE; /* Keep the complete framebuffer for unsupported topologies. */
	if (!session || !session->env || !session->owner || !session->on_monitors ||
	    !monitors || count == 0)
		return FALSE;

	length = (jsize)(count * 5U);
	array = (*session->env)->NewIntArray(session->env, length);
	if (!array)
		return FALSE;

	/* Keep the callback payload independent from FreeRDP's temporary monitor array. */
	rectangles = calloc((size_t)length, sizeof(jint));
	if (!rectangles)
	{
		(*session->env)->DeleteLocalRef(session->env, array);
		return FALSE;
	}

	for (UINT32 index = 0; index < count; index++)
	{
		const MONITOR_DEF* monitor = &monitors[index];
		const INT64 width = (INT64)monitor->right - (INT64)monitor->left + 1;
		const INT64 height = (INT64)monitor->bottom - (INT64)monitor->top + 1;

		if (width <= 0 || height <= 0 || width > BRIDGE_MAX_DISPLAY_DIMENSION ||
		    height > BRIDGE_MAX_DISPLAY_DIMENSION)
		{
			free(rectangles);
			(*session->env)->DeleteLocalRef(session->env, array);
			return FALSE;
		}

		rectangles[index * 5U] = (jint)monitor->left;
		rectangles[index * 5U + 1U] = (jint)monitor->top;
		rectangles[index * 5U + 2U] = (jint)width;
		rectangles[index * 5U + 3U] = (jint)height;
		rectangles[index * 5U + 4U] = (monitor->flags & MONITOR_PRIMARY) ? 1 : 0;
	}

	(*session->env)->SetIntArrayRegion(session->env, array, 0, length, rectangles);
	free(rectangles);
	if ((*session->env)->ExceptionCheck(session->env))
	{
		bridge_clear_java_exception(session->env);
		(*session->env)->DeleteLocalRef(session->env, array);
		return FALSE;
	}

	(*session->env)->CallVoidMethod(session->env, session->owner, session->on_monitors, array);
	(*session->env)->DeleteLocalRef(session->env, array);
	if ((*session->env)->ExceptionCheck(session->env))
	{
		bridge_clear_java_exception(session->env);
		return FALSE;
	}

	return TRUE;
}

static DWORD bridge_verify_certificate(freerdp* instance, const char* host, UINT16 port,
	                                   const char* common_name, const char* subject,
	                                   const char* issuer, const char* fingerprint, DWORD flags)
{
	bridge_session* session = instance ? bridge_session_from_context(instance->context) : NULL;
	jstring jsubject = NULL;
	jstring jissuer = NULL;
	jstring jfingerprint = NULL;
	jboolean accepted;

	(void)host;
	(void)port;
	(void)common_name;
	(void)flags;
	if (!session || !session->env || !session->owner || !session->on_certificate ||
	    bridge_should_stop(session))
		return 0;

	jsubject = (*session->env)->NewStringUTF(session->env, subject ? subject : "");
	jissuer = (*session->env)->NewStringUTF(session->env, issuer ? issuer : "");
	jfingerprint = (*session->env)->NewStringUTF(session->env, fingerprint ? fingerprint : "");
	if (!jsubject || !jissuer || !jfingerprint)
		goto rejected;

	accepted = (*session->env)->CallBooleanMethod(session->env, session->owner,
	                                             session->on_certificate, jsubject, jissuer,
	                                             jfingerprint);
	if ((*session->env)->ExceptionCheck(session->env))
		goto rejected;

	(*session->env)->DeleteLocalRef(session->env, jsubject);
	(*session->env)->DeleteLocalRef(session->env, jissuer);
	(*session->env)->DeleteLocalRef(session->env, jfingerprint);
	return accepted == JNI_TRUE ? 2U : 0U;

rejected:
	bridge_clear_java_exception(session->env);
	if (jsubject)
		(*session->env)->DeleteLocalRef(session->env, jsubject);
	if (jissuer)
		(*session->env)->DeleteLocalRef(session->env, jissuer);
	if (jfingerprint)
		(*session->env)->DeleteLocalRef(session->env, jfingerprint);
	return 0;
}

static DWORD bridge_verify_changed_certificate(
	freerdp* instance, const char* host, UINT16 port, const char* common_name, const char* subject,
	const char* issuer, const char* new_fingerprint, const char* old_subject,
	const char* old_issuer, const char* old_fingerprint, DWORD flags)
{
	(void)old_subject;
	(void)old_issuer;
	(void)old_fingerprint;
	return bridge_verify_certificate(instance, host, port, common_name, subject, issuer,
	                                 new_fingerprint, flags | VERIFY_CERT_FLAG_CHANGED);
}

static BOOL bridge_authenticate(freerdp* instance, char** username, char** password, char** domain,
	                            rdp_auth_reason reason)
{
	(void)instance;
	(void)username;
	(void)password;
	(void)domain;
	(void)reason;
	return FALSE;
}

static BOOL bridge_pre_connect(freerdp* instance)
{
	if (!instance || !instance->context || !instance->context->settings)
		return FALSE;

#if defined(CHANNEL_DISP_CLIENT)
	if (PubSub_SubscribeChannelConnected(instance->context->pubSub,
	                                     bridge_on_channel_connected) < 0)
		return FALSE;
	if (PubSub_SubscribeChannelDisconnected(instance->context->pubSub,
	                                        bridge_on_channel_disconnected) < 0)
	{
		PubSub_UnsubscribeChannelConnected(instance->context->pubSub, bridge_on_channel_connected);
		return FALSE;
	}
#endif
	return TRUE;
}

static BOOL bridge_post_connect(freerdp* instance)
{
	bridge_session* session;
	rdpContext* context;
	UINT32 width;
	UINT32 height;

	if (!instance || !instance->context)
		return FALSE;

	context = instance->context;
	session = bridge_session_from_context(context);
	if (!session || !context->settings || !context->update)
		return FALSE;

	if (!bridge_dimensions_valid(freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopWidth),
	                             freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopHeight)) ||
	    !gdi_init(instance, PIXEL_FORMAT_RGBX32))
	{
		bridge_set_error(session, BRIDGE_ERR_RENDER);
		return FALSE;
	}

	width = freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopWidth);
	height = freerdp_settings_get_uint32(context->settings, FreeRDP_DesktopHeight);
	if (!bridge_replace_bitmap(session, width, height))
	{
		bridge_set_error(session, BRIDGE_ERR_JNI);
		return FALSE;
	}

	context->update->BeginPaint = bridge_begin_paint;
	context->update->EndPaint = bridge_end_paint;
	context->update->DesktopResize = bridge_desktop_resize;
	bridge_register_monitor_callback(context);

	(*session->env)->CallVoidMethod(session->env, session->owner, session->on_connected);
	if ((*session->env)->ExceptionCheck(session->env))
	{
		bridge_clear_java_exception(session->env);
		bridge_set_error(session, BRIDGE_ERR_JNI);
		return FALSE;
	}

	return TRUE;
}

static void bridge_post_disconnect(freerdp* instance)
{
	bridge_session* session;

	if (!instance || !instance->context)
		return;

	session = bridge_session_from_context(instance->context);
	if (instance->context->gdi)
		gdi_free(instance);
	if (session && session->bitmap)
	{
		(*session->env)->DeleteGlobalRef(session->env, session->bitmap);
		session->bitmap = NULL;
		session->bitmap_width = 0;
		session->bitmap_height = 0;
	}
}

static void bridge_post_final_disconnect(freerdp* instance)
{
#if defined(CHANNEL_DISP_CLIENT)
	if (instance && instance->context && instance->context->pubSub)
	{
		PubSub_UnsubscribeChannelConnected(instance->context->pubSub,
		                                   bridge_on_channel_connected);
		PubSub_UnsubscribeChannelDisconnected(instance->context->pubSub,
		                                      bridge_on_channel_disconnected);
	}
#else
	(void)instance;
#endif
}

#if defined(CHANNEL_DISP_CLIENT)
/* The generic client loader also requests unrelated device and audio addins.
 * Only the statically linked display control channel is part of this client. */
static BOOL bridge_load_display_channel(freerdp* instance)
{
	rdpContext* context = instance->context;
	const char* names[] = { DISP_CHANNEL_NAME };
	if (!freerdp_client_add_dynamic_channel(context->settings, 1, names))
		return FALSE;
	PVIRTUALCHANNELENTRY entry = freerdp_channels_load_static_addin_entry(
	    DRDYNVC_SVC_CHANNEL_NAME, NULL, NULL,
	    FREERDP_ADDIN_CHANNEL_STATIC | FREERDP_ADDIN_CHANNEL_ENTRYEX);
	if (!entry)
		return FALSE;
	return freerdp_channels_client_load_ex(context->channels, context->settings,
	    WINPR_FUNC_PTR_CAST(entry, PVIRTUALCHANNELENTRYEX), context->settings) == 0;
}
#endif

static BOOL bridge_client_new(freerdp* instance, rdpContext* context)
{
	bridge_context* bridge = (bridge_context*)context;

	if (!instance || !bridge || !g_session)
		return FALSE;

	bridge->session = g_session;
	instance->LoadChannels = NULL;
#if defined(CHANNEL_DISP_CLIENT)
	instance->LoadChannels = bridge_load_display_channel;
#endif
	instance->PreConnect = bridge_pre_connect;
	instance->PostConnect = bridge_post_connect;
	instance->PostDisconnect = bridge_post_disconnect;
	instance->PostFinalDisconnect = bridge_post_final_disconnect;
	instance->AuthenticateEx = bridge_authenticate;
	instance->VerifyCertificateEx = bridge_verify_certificate;
	instance->VerifyChangedCertificateEx = bridge_verify_changed_certificate;
	return TRUE;
}

static void bridge_client_free(freerdp* instance, rdpContext* context)
{
	bridge_context* bridge = (bridge_context*)context;

	(void)instance;
	if (bridge)
		bridge->session = NULL;
}

static int bridge_client_start(rdpContext* context)
{
	(void)context;
	return 0;
}

static int bridge_client_stop(rdpContext* context)
{
	(void)context;
	return 0;
}

static DWORD bridge_wait_timeout(bridge_session* session)
{
	UINT64 now;
	UINT64 remaining;

	if (!session || !session->frame_pending || session->next_frame_ns == 0)
		return INFINITE;

	now = bridge_now_ns();
	if (now >= session->next_frame_ns)
		return 0;

	remaining = session->next_frame_ns - now;
	remaining = (remaining + 999999ULL) / 1000000ULL;
	if (remaining > UINT32_MAX)
		return UINT32_MAX;
	return (DWORD)remaining;
}

static INT32 bridge_event_loop(bridge_session* session)
{
	HANDLE handles[MAXIMUM_WAIT_OBJECTS];
	DWORD wait_result;
	DWORD count;
	DWORD free_count;

	if (!session || !session->context || !session->wake_event)
		return BRIDGE_ERR_CONTEXT;

	while (!freerdp_shall_disconnect_context(session->context))
	{
		if (bridge_should_stop(session))
			break;

		/* Flush button and modifier releases in the old coordinate space first. */
		if (!bridge_process_inputs(session))
		{
			bridge_set_error(session, BRIDGE_ERR_INPUT);
			break;
		}
#if defined(CHANNEL_DISP_CLIENT)
		if (!bridge_process_display_status(session) || !bridge_process_resize(session))
			break;
#endif
		if (!bridge_flush_frame(session, FALSE))
			break;

		count = 0;
		handles[count++] = session->wake_event;
		free_count = freerdp_get_event_handles(session->context, &handles[count],
		                                       MAXIMUM_WAIT_OBJECTS - count);
		if (free_count == 0)
		{
			bridge_set_error(session, BRIDGE_ERR_WAIT);
			break;
		}
		count += free_count;

		wait_result = WaitForMultipleObjects(count, handles, FALSE, bridge_wait_timeout(session));
		if (wait_result == WAIT_TIMEOUT)
		{
			if (!bridge_flush_frame(session, FALSE))
				break;
			continue;
		}
		if (wait_result == WAIT_FAILED || wait_result >= WAIT_OBJECT_0 + count)
		{
			if (!bridge_should_stop(session))
				bridge_set_error(session, BRIDGE_ERR_WAIT);
			break;
		}

		if (wait_result == WAIT_OBJECT_0)
			continue;

		if (!freerdp_check_event_handles(session->context))
		{
			if (!bridge_should_stop(session))
			{
				if (freerdp_get_last_error(session->context) == FREERDP_ERROR_SUCCESS)
					bridge_set_error(session, BRIDGE_ERR_WAIT);
			}
			break;
		}
	}

	if (session->frame_pending)
		(void)bridge_flush_frame(session, TRUE);

	return session->custom_error;
}

static void bridge_clear_password(bridge_session* session)
{
	char* password;
	size_t length;
	volatile unsigned char* bytes;

	if (!session || !session->context || !session->context->settings)
		return;

	password = freerdp_settings_get_string_writable(session->context->settings, FreeRDP_Password);
	if (!password)
		return;

	length = strlen(password);
	bytes = (volatile unsigned char*)password;
	while (length-- > 0)
		*bytes++ = 0;
	(void)freerdp_settings_set_string(session->context->settings, FreeRDP_Password, NULL);
}

static void bridge_finish(bridge_session* session, JNIEnv* env)
{
	rdpContext* context;

	if (!session)
		return;

	pthread_mutex_lock(&g_session_mutex);
	if (g_session == session)
		g_session = NULL;
	pthread_mutex_unlock(&g_session_mutex);
	context = session->context;
	if (context)
		bridge_clear_password(session);
	if (session->bitmap && env)
	{
		(*env)->DeleteGlobalRef(env, session->bitmap);
		session->bitmap = NULL;
	}
	if (session->owner && env)
	{
		(*env)->DeleteGlobalRef(env, session->owner);
		session->owner = NULL;
	}
	if (session->client_started && context)
	{
		(void)freerdp_client_stop(context);
		session->client_started = FALSE;
	}
	if (context)
	{
		freerdp_client_context_free(context);
		session->context = NULL;
	}
	if (session->wake_event)
	{
		(void)CloseHandle(session->wake_event);
		session->wake_event = NULL;
	}
	free(session);
}

JNIEXPORT jint JNICALL Java_com_orbitdesk_app_NativeRdp_run(
	JNIEnv* env, jobject thiz, jstring host, jint port, jstring username, jstring domain,
	jbyteArray password, jint width, jint height, jint screens, jint desktopScale)
{
	bridge_session* session = NULL;
	RDP_CLIENT_ENTRY_POINTS entry_points = { 0 };
	const char* host_chars = NULL;
	const char* username_chars = NULL;
	const char* domain_chars = NULL;
	char* password_chars = NULL;
	jsize password_length = 0;
	rdpSettings* settings;
	rdpContext* context;
	INT32 result = 0;
	BOOL settings_ok;
	UINT32 normalized_screens;
	UINT32 normalized_desktop_scale;
	UINT32 total_width;

	normalized_screens = bridge_normalize_screens(screens);
	normalized_desktop_scale = (UINT32)desktopScale;
	if (!env || !thiz || !host || !username || !domain || !password || port <= 0 || port > 65535 ||
	    width <= 0 || height <= 0 || !bridge_desktop_scale_valid(normalized_desktop_scale) ||
	    !bridge_display_dimensions_valid((UINT32)width, (UINT32)height, normalized_screens,
	                                     &total_width))
		return BRIDGE_ERR_BAD_ARGUMENT;

	session = (bridge_session*)calloc(1, sizeof(bridge_session));
	if (!session)
		return BRIDGE_ERR_ALLOC;
	session->desktop_scale = normalized_desktop_scale;

	session->env = env;
	session->wake_event = CreateEvent(NULL, FALSE, FALSE, NULL);
	if (!session->wake_event)
	{
		free(session);
		return BRIDGE_ERR_CONTEXT;
	}

	pthread_mutex_lock(&g_session_mutex);
	if (g_session)
	{
		pthread_mutex_unlock(&g_session_mutex);
		(void)CloseHandle(session->wake_event);
		free(session);
		return BRIDGE_ERR_BUSY;
	}
	g_session = session;
	pthread_mutex_unlock(&g_session_mutex);

	if (!bridge_prepare_java(env, session, thiz))
	{
		bridge_set_error(session, BRIDGE_ERR_JNI);
		bridge_finish(session, env);
		return BRIDGE_ERR_JNI;
	}

	(*env)->CallVoidMethod(env, session->owner, session->on_display_ready, JNI_FALSE);
	if ((*env)->ExceptionCheck(env))
	{
		bridge_clear_java_exception(env);
		bridge_set_error(session, BRIDGE_ERR_JNI);
		bridge_finish(session, env);
		return BRIDGE_ERR_JNI;
	}

	password_length = (*env)->GetArrayLength(env, password);
	if (password_length <= 0 || password_length > 16384)
	{
		result = BRIDGE_ERR_BAD_ARGUMENT;
		goto cleanup_strings;
	}
	password_chars = calloc((size_t)password_length + 1, 1);
	if (!password_chars)
	{
		result = BRIDGE_ERR_ALLOC;
		goto cleanup_strings;
	}
	(*env)->GetByteArrayRegion(env, password, 0, password_length, (jbyte*)password_chars);
	host_chars = (*env)->GetStringUTFChars(env, host, NULL);
	username_chars = (*env)->GetStringUTFChars(env, username, NULL);
	domain_chars = (*env)->GetStringUTFChars(env, domain, NULL);
	if (!host_chars || !username_chars || !domain_chars)
	{
		bridge_clear_java_exception(env);
		result = BRIDGE_ERR_JNI;
		goto cleanup_strings;
	}

	entry_points.Size = sizeof(RDP_CLIENT_ENTRY_POINTS_V1);
	entry_points.Version = RDP_CLIENT_INTERFACE_VERSION;
	entry_points.ContextSize = (DWORD)sizeof(bridge_context);
	entry_points.ClientNew = bridge_client_new;
	entry_points.ClientFree = bridge_client_free;
	entry_points.ClientStart = bridge_client_start;
	entry_points.ClientStop = bridge_client_stop;
	context = freerdp_client_context_new(&entry_points);
	if (!context || !context->instance)
	{
		result = BRIDGE_ERR_CONTEXT;
		goto cleanup_strings;
	}

	pthread_mutex_lock(&g_session_mutex);
	session->context = context;
	pthread_mutex_unlock(&g_session_mutex);
	bridge_register_monitor_callback(context);

	settings = context->settings;
	settings_ok = settings && freerdp_settings_set_string(settings, FreeRDP_ServerHostname, host_chars) &&
	              freerdp_settings_set_uint32(settings, FreeRDP_ServerPort, (UINT32)port) &&
	              freerdp_settings_set_string(settings, FreeRDP_Username, username_chars) &&
	              freerdp_settings_set_string(settings, FreeRDP_Domain, domain_chars) &&
	              freerdp_settings_set_string(settings, FreeRDP_Password, password_chars) &&
	              freerdp_settings_set_uint32(settings, FreeRDP_DesktopWidth, total_width) &&
	              freerdp_settings_set_uint32(settings, FreeRDP_DesktopHeight, (UINT32)height) &&
	              freerdp_settings_set_uint32(settings, FreeRDP_DesktopPhysicalWidth,
	                                          bridge_physical_dimension(total_width)) &&
	              freerdp_settings_set_uint32(settings, FreeRDP_DesktopPhysicalHeight,
                                          bridge_physical_dimension((UINT32)height)) &&
	              freerdp_settings_set_uint32(settings, FreeRDP_DesktopScaleFactor,
                                          normalized_desktop_scale) &&
	              freerdp_settings_set_uint32(settings, FreeRDP_DeviceScaleFactor,
                                          BRIDGE_DEVICE_SCALE_FACTOR) &&
	              bridge_set_monitor_layout(settings, (UINT32)width, (UINT32)height,
	                                         normalized_screens, normalized_desktop_scale) &&
	              freerdp_settings_set_bool(settings, FreeRDP_HasMonitorAttributes,
                                        normalized_desktop_scale != 0) &&
	              freerdp_settings_set_bool(settings, FreeRDP_SupportMonitorLayoutPdu, TRUE) &&
	              freerdp_settings_set_uint32(settings, FreeRDP_ColorDepth, 32) &&
	              freerdp_settings_set_bool(settings, FreeRDP_ExtSecurity, TRUE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_NlaSecurity, TRUE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_TlsSecurity, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_RdpSecurity, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_RdstlsSecurity, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_NegotiateSecurityLayer, TRUE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_UseRdpSecurityLayer, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_IgnoreCertificate, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_Authentication, TRUE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_AuthenticationOnly, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_CredentialsFromStdin, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_UseCommonStdioCallbacks, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_AutoReconnectionEnabled, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_SoftwareGdi, TRUE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_RedirectClipboard, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_DeviceRedirection, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_NetworkAutoDetect, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_SupportHeartbeatPdu, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_SupportGraphicsPipeline, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_SupportDynamicChannels, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_SupportMultitransport, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_AudioPlayback, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_AudioCapture, FALSE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_DesktopResize, TRUE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_UnicodeInput, TRUE) &&
	              freerdp_settings_are_valid(settings);
#if defined(CHANNEL_DISP_CLIENT)
	settings_ok = settings_ok &&
	              freerdp_settings_set_bool(settings, FreeRDP_SupportDynamicChannels, TRUE) &&
	              freerdp_settings_set_bool(settings, FreeRDP_SupportDisplayControl, TRUE);
#endif
	OPENSSL_cleanse(password_chars, (size_t)password_length);
	(*env)->SetByteArrayRegion(env, password, 0, password_length, (const jbyte*)password_chars);
	free(password_chars);
	password_chars = NULL;
	if (!settings_ok)
	{
		bridge_set_error(session, BRIDGE_ERR_SETTINGS);
		result = BRIDGE_ERR_SETTINGS;
		goto cleanup_strings;
	}

	if (!bridge_should_stop(session))
	{
		if (freerdp_client_start(context) != 0)
		{
			bridge_set_error(session, BRIDGE_ERR_CLIENT);
			result = BRIDGE_ERR_CLIENT;
			goto cleanup_strings;
		}
		session->client_started = TRUE;
		if (!freerdp_connect(context->instance))
			result = (INT32)freerdp_get_last_error(context);
		else
			result = bridge_event_loop(session);
		if (!freerdp_disconnect(context->instance) && result == 0)
			result = (INT32)freerdp_get_last_error(context);
	}
	else
	{
		freerdp_set_last_error(context, FREERDP_ERROR_CONNECT_CANCELLED);
		result = (INT32)FREERDP_ERROR_CONNECT_CANCELLED;
	}

	if (session->custom_error != 0)
		result = session->custom_error;
	if (result == 0 && freerdp_get_last_error(context) != FREERDP_ERROR_SUCCESS)
		result = (INT32)freerdp_get_last_error(context);

cleanup_strings:
	if (password_chars)
	{
		OPENSSL_cleanse(password_chars, (size_t)password_length);
		free(password_chars);
	}
	if (domain_chars)
		(*env)->ReleaseStringUTFChars(env, domain, domain_chars);
	if (username_chars)
		(*env)->ReleaseStringUTFChars(env, username, username_chars);
	if (host_chars)
		(*env)->ReleaseStringUTFChars(env, host, host_chars);

	if (session->custom_error != 0)
		result = session->custom_error;
	bridge_finish(session, env);
	return (jint)result;
}

JNIEXPORT void JNICALL Java_com_orbitdesk_app_NativeRdp_stop(JNIEnv* env, jobject thiz)
{
	pthread_mutex_lock(&g_session_mutex);
	if (g_session && bridge_session_is_owner(env, g_session, thiz))
	{
		g_session->stop_requested = TRUE;
		if (g_session->context)
		{
			freerdp_set_last_error(g_session->context, FREERDP_ERROR_CONNECT_CANCELLED);
			(void)freerdp_abort_connect_context(g_session->context);
		}
		if (g_session->wake_event)
			(void)SetEvent(g_session->wake_event);
	}
	pthread_mutex_unlock(&g_session_mutex);
}

JNIEXPORT jboolean JNICALL Java_com_orbitdesk_app_NativeRdp_resize(JNIEnv* env, jobject thiz,
	                                                                jint width, jint height,
	                                                                jint screens)
{
#if !defined(CHANNEL_DISP_CLIENT)
	UINT32 total_width;
#endif
	UINT32 normalized_screens = bridge_normalize_screens(screens);

#if defined(CHANNEL_DISP_CLIENT)
	return bridge_queue_resize(env, thiz, (UINT32)width, (UINT32)height, normalized_screens)
	           ? JNI_TRUE
	           : JNI_FALSE;
#else
	(void)env;
	(void)thiz;
	if (width <= 0 || height <= 0 ||
	    !bridge_display_dimensions_valid((UINT32)width, (UINT32)height, normalized_screens,
	                                     &total_width))
		return JNI_FALSE;

	/* The disp/drdynvc channel is deliberately not claimed until its native build is enabled. */
	(void)total_width;
	return JNI_FALSE;
#endif
}

JNIEXPORT void JNICALL Java_com_orbitdesk_app_NativeRdp_pointer(JNIEnv* env, jobject thiz, jint flags,
	                                                            jint x, jint y)
{
	bridge_input_event event;

	if (!env || x < 0 || y < 0 || x > UINT16_MAX || y > UINT16_MAX)
		return;

	event.type = BRIDGE_INPUT_POINTER;
	event.a = flags;
	event.b = x;
	event.c = y;
	event.down = FALSE;
	(void)bridge_queue_input_for_owner(env, thiz, &event);
}

JNIEXPORT void JNICALL Java_com_orbitdesk_app_NativeRdp_key(JNIEnv* env, jobject thiz,
	                                                         jint scan_code, jboolean down)
{
	bridge_input_event event;

	if (!env || scan_code < 0 || scan_code > 0x1FF)
		return;

	event.type = BRIDGE_INPUT_KEY;
	event.a = scan_code;
	event.b = 0;
	event.c = 0;
	event.down = (down == JNI_TRUE) ? TRUE : FALSE;
	(void)bridge_queue_input_for_owner(env, thiz, &event);
}

JNIEXPORT void JNICALL Java_com_orbitdesk_app_NativeRdp_unicode(JNIEnv* env, jobject thiz,
	                                                             jint unit, jboolean down)
{
	bridge_input_event event;

	if (!env || unit < 0 || unit > UINT16_MAX)
		return;

	event.type = BRIDGE_INPUT_UNICODE;
	event.a = unit;
	event.b = 0;
	event.c = 0;
	event.down = (down == JNI_TRUE) ? TRUE : FALSE;
	(void)bridge_queue_input_for_owner(env, thiz, &event);
}
