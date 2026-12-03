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

## 1.0.6

- 该版本发布时未填写更新说明。
