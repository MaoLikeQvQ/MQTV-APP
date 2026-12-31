#include <DefaultTurboModuleManagerDelegate.h>
#include <FBReactNativeSpec.h>
#include <fbjni/fbjni.h>

// RN's built-in modules (PlatformConstants, UIManager...) are generated in ReactAndroid.
// The app-specific Java package is registered separately by NextRenderer.
extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    return facebook::jni::initialize(vm, [] {
        facebook::react::DefaultTurboModuleManagerDelegate::javaModuleProvider =
            &facebook::react::FBReactNativeSpec_ModuleProvider;
    });
}
