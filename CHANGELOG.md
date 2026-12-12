<!--
更新日志 / 发布说明

这个文件的全文会被 .github/workflows/release.yml 直接当作 GitHub Release 的「说明」(body)：
https://github.com/Jinxi4899/KernelSU-ViVO/releases

Manager 首页的「发现新版本」弹窗读的就是这份说明（Markdown 渲染），由
manager/.../ui/util/Downloader.kt 里的 checkNewVersion() 从
https://api.github.com/repos/Jinxi4899/KernelSU-ViVO/releases/latest 的 body 字段取得。

发版流程：
1. 在下面的「未发布」小节里写本次改动，面向用户描述，不要堆 commit hash；
2. 触发 `编译release并发布`，填好 tag，整份文件即成为该 Release 的说明；
3. 发布后把「未发布」标题改成对应版本号（如 `## 1.0.7`），下次发版在最上面再加一个「未发布」小节。

注意：这段 HTML 注释在 Release 页面和 App 里都不会显示，可以放心留在这里当说明用。
-->

## 未发布

- 暂无

## 1.0.8

### 更新内容

- 合入上游 [tiann/KernelSU#4067](https://github.com/tiann/KernelSU/pull/4067)：内核新增 UID 策略快照与变更通知。
  - 新增 `KSU_IOCTL_GET_UID_POLICY_SNAPSHOT`：读取当前已记录 UID 的授权状态与模块卸载策略，并返回快照代数。
  - 新增 `KSU_IOCTL_GET_UID_POLICY_EVENT_FD`：通过 poll/read 监听 UID 策略变更，变更可能合并通知。
  - allowlist、内核侧 Manager 身份跟踪与包观察逻辑同步适配。
- ksud 新增 UID 策略快照与事件 fd 的调用封装，unload 时同步关闭 `[ksu_uid_policy]` fd。
- UAPI 版本由 6 升至 7。

### 兼容性

- 本版本需要同时更新 Manager APK 与 LKM：
  - 新 Manager + 旧 LKM：首页提示需要更新内核；
  - 新 LKM + 旧 Manager：首页提示需要更新 Manager。
- Manager 界面与 1.0.7 一致，无 UI 或主题变化。

### 说明

- UID 策略接口目前主要由内核与 ksud 使用，日常授权、模块管理等流程无感知；它为后续 UID 策略的实时同步提供基础。

## 1.0.6

- 该版本发布时未填写更新说明。
