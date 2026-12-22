# Uses distill for Gradle when available; otherwise invokes Gradle directly.
# https://github.com/lycaennaa/distill

distill_available := `command -v distill >/dev/null 2>&1 && printf true || printf false`
gradle := if distill_available == "true" { "distill gradle" } else { "./gradlew" }

# SDK location, resolved from the current user's profile instead of a
# committed local.properties: ANDROID_HOME / ANDROID_SDK_ROOT win, else
# the per-OS default under $HOME. Exported so every recipe sees it.
mac_sdk_dir := env_var("HOME") + "/Library/Android/sdk"
linux_sdk_dir := env_var("HOME") + "/Android/Sdk"
# Empty strings count as unset: an exported-but-empty ANDROID_HOME
# must fall through instead of shadowing a valid ANDROID_SDK_ROOT
# or the per-OS default.
sdk_dir := if env_var_or_default("ANDROID_HOME", "") != "" { env_var("ANDROID_HOME") } else if env_var_or_default("ANDROID_SDK_ROOT", "") != "" { env_var("ANDROID_SDK_ROOT") } else if os() == "macos" { mac_sdk_dir } else { linux_sdk_dir }
export ANDROID_HOME := sdk_dir

# Fail fast with the resolution named, instead of Gradle's generic
# "SDK location not found" when the resolved directory is absent.
@sdk-check:
    test -d "{{sdk_dir}}" || { echo "Android SDK not found at {{sdk_dir}} (resolved from ANDROID_HOME / ANDROID_SDK_ROOT / \$HOME default). Set ANDROID_HOME to your SDK." >&2; exit 1; }

worktree_root := justfile_directory()
worktree_build_dir := worktree_root + "/.build"

@default:
    just --list

@setup: sdk-check
    {{gradle}} help

@build: sdk-check
    {{gradle}} :app:assembleDebug

@build-release: sdk-check
    {{gradle}} :app:assembleRelease

@test: sdk-check
    {{gradle}} :app:testDebugUnitTest

@lint: sdk-check
    {{gradle}} :app:lintDebug

@check: test lint

@ci: check build-release

@run: sdk-check
    {{gradle}} :app:installDebug

@clean: sdk-check
    {{gradle}} clean
    rm -rf "{{worktree_build_dir}}"

@package: build-release

@dependencies: sdk-check
    {{gradle}} :app:dependencies --configuration releaseRuntimeClasspath

@test-dependencies: sdk-check
    {{gradle}} :app:dependencies --configuration debugUnitTestRuntimeClasspath
