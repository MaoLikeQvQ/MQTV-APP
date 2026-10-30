# 更新流程隔离验证

仅在临时模拟器运行。候选 APK 是无界面测试包，**绝不能点击安装**；安装器验证后返回。

```sh
python3 tools/app-update-probe/prepare_candidate.py
python3 tools/app-update-probe/fixture_server.py --apk /tmp/tv-app-update-candidate.apk
bash ./gradlew -I tools/app-update-probe/probe.init.gradle -PappUpdateUrl=http://127.0.0.1:18761/api/update :app:assembleMobileDebug :app:assembleMobileDebugAndroidTest --console=plain
adb -s emulator-5580 reverse tcp:18761 tcp:18761
adb -s emulator-5580 install -r app/build/outputs/apk/mobile/debug/app-mobile-arm64-v8a-debug.apk
adb -s emulator-5580 install -r app/build/outputs/apk/androidTest/mobile/debug/app-mobile-debug-androidTest.apk
adb -s emulator-5580 shell appops set com.fongmi.android.tv REQUEST_INSTALL_PACKAGES allow
adb -s emulator-5580 shell am instrument -w com.fongmi.android.tv.test/com.fongmi.android.tv.probe.AppUpdateProbe
adb -s emulator-5580 shell am force-stop com.fongmi.android.tv
adb -s emulator-5580 shell am instrument -w -e phase restart com.fongmi.android.tv.test/com.fongmi.android.tv.probe.AppUpdateProbe
```

探针验证下载按钮消失、说明下方内联进度、关闭弹窗继续下载、版本更新行右侧圆环与其左侧百分比、完成后恢复箭头（左侧信息图标和底部导航不变）、重开弹窗、完成提示、稍后安装持久化、真实 APK 校验与错误摘要/大小拒绝。第二阶段验证冷启动打开系统安装器并取消。探针拒绝真实手机。

测试构建通过 -PappUpdateUrl 覆盖更新接口，只供模拟器使用；资源接口需通过 BACKEND_BASE_URL 或 -PresourceFeedUrl 配置为隔离环境。发布前必须去掉测试覆盖参数，并设置正式 BACKEND_BASE_URL 重新构建。
