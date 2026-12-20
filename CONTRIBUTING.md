# Contributing to StretchBox · 参与开发

## Choose a version

Use `main` for the default source. To reproduce an APK, start from its release tag. The touch regression suite belongs to [preview-62081022](https://github.com/tgvhjtf-crypto/-de-/tree/preview-62081022). The commands below build that preview in a new directory.

请按安装包的发布标签选择源码。下面的命令在新目录中构建触摸修正测试版。使用 JDK 21、Gradle 8.13 和 Android SDK 36，设置好 `ANDROID_HOME`。主分支使用 JDK 17，构建方式见[工作流](.github/workflows/build.yml)。

## Build and check

Install JDK 21, Gradle 8.13 and Android SDK Platform 36. Set `ANDROID_HOME` to the SDK path. On Linux or macOS, run the following from a directory where you can create a new checkout.

```bash
git clone --branch preview-62081022 --depth 1 https://github.com/tgvhjtf-crypto/-de-.git stretchbox-preview
cd stretchbox-preview
mkdir -p xposedstub/classes app/libs
javac --release 17 -d xposedstub/classes $(find xposedstub/src -name '*.java')
jar cf app/libs/xposed-api-stub.jar -C xposedstub/classes .
gradle testDebugUnitTest assembleDebug
```

The Xposed stub supplies compile-time API signatures. The test report is at `app/build/reports/tests/testDebugUnitTest/index.html`. The local APK is at `app/build/outputs/apk/debug/app-debug.apk`. You do not need production signing credentials. Debug builds use a different signature and cannot update an official installation in place.

To check the default branch, start from a fresh clone of `main`, compile the stub as above with JDK 17, and run `gradle assembleDebug`. Never upload keystores, credential files or tokens.

## Report or fix a bug

- Search [existing issues](https://github.com/tgvhjtf-crypto/-de-/issues) for the same device and version. Describe the expected and observed behavior, including whether it happens after rotation or switching apps.
- For touch problems, test the center and corners, then drag with two fingers. Record the display size, orientation, ratio, launch mode and any manual offsets. Remove account data, pairing codes and device identifiers from attachments.
- Base a focused pull request on the branch you tested. Include a reproducible case, the commands you ran, and the checks that still need a physical device. For UI changes, include the locale and screen size.
- For performance claims, compare the same device, scene, temperature and frame cap. Refresh rate in Hz alone cannot establish game FPS or touch latency.

请使用[问题模板](https://github.com/tgvhjtf-crypto/-de-/issues/new/choose)记录版本、机型、复现步骤和实际结果。请勿上传配对码、令牌、设备标识或完整日志。提交改动时写明测试过的分支、验证命令和仍需真机复测的项目。
