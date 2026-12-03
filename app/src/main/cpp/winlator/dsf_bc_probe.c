/*
 * DOES THE PHONE'S OWN VULKAN DRIVER SAMPLE BC TEXTURES? (fix/duo-city-memory; the owner, 2026-12-02, the Retroid Pocket Duo: "on the
 * duo I loaded in to stormwind and the same thing happened. 8 seconds then crash", the graphics "already on the lowest possible
 * everything". Its second Stormwind kill: the game flat at ~3.07 GB while its GPU memory went 706 -> 1494 MB in about 5 s; test
 * 1560's perf start: "BCn emulation auto (WRAPPER_EMULATE_BCN 3)" and only a GLES hint for BC, "Vulkan's own feature is not read").
 *
 * THE VULKAN ANSWER, read as the Wrapper reads it (GameNative mesa src/vulkan/wrapper/wrapper_physical_device.c): in auto mode a
 * Qualcomm proprietary driver >= 512.530 emulates nothing when VkPhysicalDeviceFeatures.textureCompressionBC is set, and every BC
 * format when it is not; wrapper_probe_native_bcn calls a format native when its optimal tiling has SAMPLED_IMAGE +
 * SAMPLED_IMAGE_FILTER_LINEAR + TRANSFER_DST. Only the phone's own driver (libvulkan.so, the "System" driver): one instance with no
 * layer and no extension, the first physical device, destroyed before returning. Nothing is created on the device.
 *
 * Returns [textureCompressionBC 0/1, the native formats' mask (bit n = VK_FORMAT_BC1_RGB_UNORM_BLOCK + n, the 16 BC formats),
 * vendorID, driverVersion]; null = unreadable.
 */
#include <jni.h>
#include <dlfcn.h>
#include <string.h>
#include <vulkan/vulkan.h>

JNIEXPORT jlongArray JNICALL
Java_app_gamenative_ui_screen_wow_VulkanBcProbe_read(JNIEnv *env, jclass cls) {
    (void) cls;
    void *lib = dlopen("libvulkan.so", RTLD_LOCAL | RTLD_NOW);
    if (!lib) return NULL;
    jlong vals[4] = {0, 0, 0, 0};
    int ok = 0;
    VkInstance instance = VK_NULL_HANDLE;
    PFN_vkDestroyInstance destroy = NULL;
    PFN_vkGetInstanceProcAddr gip = (PFN_vkGetInstanceProcAddr) dlsym(lib, "vkGetInstanceProcAddr");
    PFN_vkCreateInstance create = gip ? (PFN_vkCreateInstance) gip(VK_NULL_HANDLE, "vkCreateInstance") : NULL;
    if (create) {
        VkApplicationInfo app;
        memset(&app, 0, sizeof app);
        app.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
        app.pApplicationName = "DS Forever BC probe";
        app.apiVersion = VK_API_VERSION_1_0;
        VkInstanceCreateInfo ci;
        memset(&ci, 0, sizeof ci);
        ci.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
        ci.pApplicationInfo = &app;
        if (create(&ci, NULL, &instance) != VK_SUCCESS) instance = VK_NULL_HANDLE;
    }
    if (instance != VK_NULL_HANDLE) {
        destroy = (PFN_vkDestroyInstance) gip(instance, "vkDestroyInstance");
        PFN_vkEnumeratePhysicalDevices enumerate = (PFN_vkEnumeratePhysicalDevices) gip(instance, "vkEnumeratePhysicalDevices");
        PFN_vkGetPhysicalDeviceFeatures features = (PFN_vkGetPhysicalDeviceFeatures) gip(instance, "vkGetPhysicalDeviceFeatures");
        PFN_vkGetPhysicalDeviceFormatProperties format =
            (PFN_vkGetPhysicalDeviceFormatProperties) gip(instance, "vkGetPhysicalDeviceFormatProperties");
        PFN_vkGetPhysicalDeviceProperties props = (PFN_vkGetPhysicalDeviceProperties) gip(instance, "vkGetPhysicalDeviceProperties");
        VkPhysicalDevice devs[4];
        uint32_t n = 4;
        VkResult r = enumerate ? enumerate(instance, &n, devs) : VK_ERROR_INITIALIZATION_FAILED;
        if ((r == VK_SUCCESS || r == VK_INCOMPLETE) && n > 0 && features && format && props) {
            VkPhysicalDeviceFeatures f;
            memset(&f, 0, sizeof f);
            features(devs[0], &f);
            const VkFormatFeatureFlags need = VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT | VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT |
                VK_FORMAT_FEATURE_TRANSFER_DST_BIT;
            jlong mask = 0;
            for (int fmt = VK_FORMAT_BC1_RGB_UNORM_BLOCK; fmt <= VK_FORMAT_BC7_SRGB_BLOCK; fmt++) {
                VkFormatProperties fp;
                memset(&fp, 0, sizeof fp);
                format(devs[0], (VkFormat) fmt, &fp);
                if ((fp.optimalTilingFeatures & need) == need) mask |= (jlong) 1 << (fmt - VK_FORMAT_BC1_RGB_UNORM_BLOCK);
            }
            VkPhysicalDeviceProperties p;
            memset(&p, 0, sizeof p);
            props(devs[0], &p);
            vals[0] = f.textureCompressionBC ? 1 : 0;
            vals[1] = mask;
            vals[2] = (jlong) p.vendorID;
            vals[3] = (jlong) p.driverVersion;
            ok = 1;
        }
        if (destroy) destroy(instance, NULL);
    }
    dlclose(lib);
    if (!ok) return NULL;
    jlongArray out = (*env)->NewLongArray(env, 4);
    if (out) (*env)->SetLongArrayRegion(env, out, 0, 4, vals);
    return out;
}
