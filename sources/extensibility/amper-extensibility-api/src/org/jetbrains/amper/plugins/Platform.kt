package org.jetbrains.amper.plugins

/**
 * A platform that a module can be compiled for, as named in `product.platforms` in `module.yaml`.
 */
enum class Platform {
    @EnumValue("jvm")
    Jvm,

    @EnumValue("android")
    Android,

    @EnumValue("js")
    Js,

    @EnumValue("wasmJs")
    WasmJs,

    @EnumValue("wasmWasi")
    WasmWasi,

    @EnumValue("linuxX64")
    LinuxX64,

    @EnumValue("linuxArm64")
    LinuxArm64,

    @EnumValue("macosX64")
    MacosX64,

    @EnumValue("macosArm64")
    MacosArm64,

    @EnumValue("tvosArm64")
    TvosArm64,

    @EnumValue("tvosX64")
    TvosX64,

    @EnumValue("tvosSimulatorArm64")
    TvosSimulatorArm64,

    @EnumValue("iosArm64")
    IosArm64,

    @EnumValue("iosSimulatorArm64")
    IosSimulatorArm64,

    @EnumValue("iosX64")
    IosX64,

    @EnumValue("watchosArm64")
    WatchosArm64,

    @EnumValue("watchosArm32")
    WatchosArm32,

    @EnumValue("watchosDeviceArm64")
    WatchosDeviceArm64,

    @EnumValue("watchosSimulatorArm64")
    WatchosSimulatorArm64,

    @EnumValue("mingwX64")
    MingwX64,

    @EnumValue("androidNativeArm32")
    AndroidNativeArm32,

    @EnumValue("androidNativeArm64")
    AndroidNativeArm64,

    @EnumValue("androidNativeX64")
    AndroidNativeX64,

    @EnumValue("androidNativeX86")
    AndroidNativeX86,
}
