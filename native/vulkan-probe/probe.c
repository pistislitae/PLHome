/*
 * PLHome Vulkan probe. Asks the Vulkan loader and each GPU driver what versions they report,
 * so a phone's result can be compared with llama.cpp's requirement (Vulkan 1.2, checked at
 * ggml_vk_instance_init in ggml/src/ggml-vulkan/ggml-vulkan.cpp, llama.cpp v0.5.0).
 *
 * The loader is opened with dlopen("libvulkan.so"), so this binary needs no Vulkan library at
 * link time and runs on any phone that has one. Only the headers are needed to build it:
 *
 *   aarch64-linux-android29-clang -fPIE -pie -I<Vulkan-Headers>/include -o probe probe.c -ldl
 */
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>

#define VK_NO_PROTOTYPES
#include <vulkan/vulkan.h>

static const char *device_type(VkPhysicalDeviceType t) {
    switch (t) {
    case VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU: return "integrated GPU";
    case VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU: return "discrete GPU";
    case VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU: return "virtual GPU";
    case VK_PHYSICAL_DEVICE_TYPE_CPU: return "CPU (software)";
    default: return "other";
    }
}

/* "1.2.0" for a packed Vulkan version. */
static void format_version(uint32_t v, char *buf, size_t size) {
    snprintf(buf, size, "%u.%u.%u", VK_VERSION_MAJOR(v), VK_VERSION_MINOR(v), VK_VERSION_PATCH(v));
}

static void print_gate(const char *what, uint32_t version) {
    char text[32];
    format_version(version, text, sizeof text);
    printf("  %s %s: %s\n", what, text,
           version >= VK_API_VERSION_1_2 ? "meets 1.2" : "BELOW 1.2");
}

int main(void) {
    // Android ships libvulkan.so; desktop Linux ships only the versioned libvulkan.so.1.
    void *lib = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (!lib) lib = dlopen("libvulkan.so.1", RTLD_NOW | RTLD_LOCAL);
    if (!lib) {
        printf("dlopen(libvulkan.so) failed: %s\n", dlerror());
        return 2;
    }

    PFN_vkEnumerateInstanceVersion enumerate_version =
        (PFN_vkEnumerateInstanceVersion)dlsym(lib, "vkEnumerateInstanceVersion");
    PFN_vkCreateInstance create_instance = (PFN_vkCreateInstance)dlsym(lib, "vkCreateInstance");
    PFN_vkDestroyInstance destroy_instance = (PFN_vkDestroyInstance)dlsym(lib, "vkDestroyInstance");
    PFN_vkEnumeratePhysicalDevices enumerate_devices =
        (PFN_vkEnumeratePhysicalDevices)dlsym(lib, "vkEnumeratePhysicalDevices");
    PFN_vkGetPhysicalDeviceProperties get_properties =
        (PFN_vkGetPhysicalDeviceProperties)dlsym(lib, "vkGetPhysicalDeviceProperties");
    if (!create_instance || !destroy_instance || !enumerate_devices || !get_properties) {
        printf("the loader is missing core Vulkan entry points (loader too old or not Vulkan)\n");
        return 2;
    }

    uint32_t loader = VK_API_VERSION_1_0;
    if (enumerate_version) {
        VkResult r = enumerate_version(&loader);
        if (r != VK_SUCCESS) {
            printf("vkEnumerateInstanceVersion failed: %d\n", (int)r);
            return 2;
        }
        char text[32];
        format_version(loader, text, sizeof text);
        printf("loader (vkEnumerateInstanceVersion): %s\n", text);
    } else {
        printf("loader (vkEnumerateInstanceVersion): not exported, so the loader is Vulkan 1.0\n");
    }

    VkApplicationInfo app = {.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.pApplicationName = "plhome-vulkan-probe";
    app.apiVersion = loader;
    VkInstanceCreateInfo info = {.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    info.pApplicationInfo = &app;

    VkInstance instance = VK_NULL_HANDLE;
    VkResult r = create_instance(&info, NULL, &instance);
    if (r != VK_SUCCESS) {
        printf("vkCreateInstance failed: %d\n", (int)r);
        return 3;
    }

    uint32_t count = 0;
    r = enumerate_devices(instance, &count, NULL);
    if (r != VK_SUCCESS) {
        printf("vkEnumeratePhysicalDevices failed: %d\n", (int)r);
        destroy_instance(instance, NULL);
        return 3;
    }
    VkPhysicalDevice *devices = calloc(count ? count : 1, sizeof *devices);
    if (!devices) {
        destroy_instance(instance, NULL);
        return 3;
    }
    enumerate_devices(instance, &count, devices);
    printf("physical devices: %u\n", count);

    for (uint32_t i = 0; i < count; i++) {
        VkPhysicalDeviceProperties p;
        get_properties(devices[i], &p);
        char api[32];
        format_version(p.apiVersion, api, sizeof api);
        printf("\ndevice %u: %s\n", i, p.deviceName);
        printf("  type: %s, vendor 0x%04x, device 0x%04x\n",
               device_type(p.deviceType), (unsigned)p.vendorID, (unsigned)p.deviceID);
        printf("  driver apiVersion: %s, driverVersion: %u (0x%08x)\n",
               api, (unsigned)p.driverVersion, (unsigned)p.driverVersion);
        print_gate("loader for llama.cpp's init check:", loader);
        print_gate("device apiVersion:", p.apiVersion);
    }
    if (count == 0) printf("no Vulkan physical devices\n");

    free(devices);
    destroy_instance(instance, NULL);
    dlclose(lib);
    return 0;
}
