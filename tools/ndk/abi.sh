# Variables de compilación compartidas por los motores Android.
select_android_abi() {
    abi=$1
    api=24
    case "$abi" in
        armeabi-v7a) bits=32; triple=armv7a-linux-androideabi; cpu=arm; machine=ARM ;;
        arm64-v8a) bits=64; triple=aarch64-linux-android; cpu=aarch64; machine=AArch64 ;;
        x86) bits=32; triple=i686-linux-android; cpu=x86; machine='Intel 80386' ;;
        x86_64) bits=64; triple=x86_64-linux-android; cpu=x86_64; machine='Advanced Micro Devices X86-64' ;;
        riscv64) bits=64; triple=riscv64-linux-android; cpu=riscv64; machine=RISC-V; api=36 ;;
        *) echo "ABI desconocida: $abi" >&2; return 1 ;;
    esac
    target="$triple$api"
    case "$abi" in
        arm*) destdir="$root/fake_root_${bits}_bit" ;;
        *) destdir="${NATIVE_BUILD_DIR:?Define NATIVE_BUILD_DIR}/$abi/stage" ;;
    esac
    jni="${JNI_OUTPUT:-$root/app/src/main/jniLibs}/$abi"
    if [[ $abi == riscv64 && "$jni" == "$root/app/src/main/jniLibs/"* ]]; then
        echo 'RISC-V requiere un JNI_OUTPUT experimental separado' >&2
        return 1
    fi
}
