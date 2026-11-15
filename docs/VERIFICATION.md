# 实施与验收记录

日期：2026-11-15。当前交付为可安装开发测试版，**完整迁移目标尚未验收完成**，不能标记所有远程功能通过。

## 已有证据

0.1.5（本地构建与静态质量修复）完成 kapt 向 KSP（`2.1.20-1.0.32`）迁移，为 Release 构建启用 R8 代码与资源压缩（[app/proguard-rules.pro](../app/proguard-rules.pro)，`Peach-Android-0.1.5.apk` 从压缩前约 16.4 MB 降至 3,683,951 字节 / 3.5 MB，`Peach-Android-0.1.5-debug.apk` 为 23,866,603 字节 / 23 MB），补充 Release 签名校验与 `REQUIRE_RELEASE_SIGNING` 严格模式，将历史 `dist/` APK 移出 Git 索引并加入 `.gitignore`，同时修复 `tools/package_apk.py` 与 `.github/workflows/build-apk.yml` 的陈旧产物残留问题。逻辑与体验层面修复协议动作映射（`/api/feeds` 与 `/api/feed` 复用 `feeds` 家族）、结构化筛选器（`FilterDialog` 适配布尔开关、库/地区/标签芯片筛选）、`CatalogPaging.append` 浅拷贝去重与 `Dispatchers.Default`/`IO` 后台解析、Room 缓存上限裁剪（`pruneCache(..., 100)`）及退出登录清缓存、字幕格式 MIME 推断与清晰度切换/临时缓存清理、非纯数字资产 ID（`idOrRaw` / `idOrNull`）与不修改原对象拷贝保护、Android 12+ 自动/无缝画中画及 `sourceRectHint` 绑定、播放列表（`PlaylistsContent` / `AddToPlaylistDialog`）与云下载（`DownloadsContent`）原生面板、目录批量操作（喜欢/看过/稍后看/加入列表/二次确认弃置）与详情页快速看过/评分交互、`TopAppBar` HTTP 未加密提示回归，以及高频随机点击进度条导致的播放失败问题（拆分为仅真实暂停触发 `flush`、媒体专用独立 `mediaHttp` 并发池、`180ms`/缓冲期 `seek` 合并与末尾安全钳制、优先 `/api/stream-plan` 会话直连、时间轴预览防抖与采样尺寸限制、`DefaultLoadErrorHandlingPolicy(6)` 指数退避重试及已播放会话有限静默自愈）。本地已验证：`./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug :app:assembleRelease :app:assembleDebug` 退出码 0，JVM 单元测试 33 项全部通过（新增 `RegressionFixesTest` 6 项、`PlaybackSeekResilienceTest` 4 项），Instrumentation 测试源码编译通过（本次未连接真机或模拟器运行端到端用例），Android Lint 检查 0 错误、代码/资源/清单警告全部清零（仅剩 16 条 `GradleDependency` 依赖升级提示），`python3 tools/package_apk.py` 打包及 APK 完整性校验通过。

0.1.3 优化 4K 直连与关键帧秒开、播放返回直退、画面比例（Fit/Crop/Fill）循环与切换、多音轨选择切换、双击分区手势（左侧退10s/右侧进10s/中间暂停播放）、全屏挖孔屏延伸、Coil 250MB 磁盘缓存与异步 SecretStore，以及瀑布流与全局 Lazy 列表稳定 key 与 contentType 性能调优。22 项 JVM 测试全部通过；Android 13 (API 33) 模拟器端到端执行全部 14 项原生集成与回归用例（13 项通过，1 项预设跳过，0 失败），覆盖完整 435 项分页加载及 503 重试、艺人作品与标签导航、系统返回键回退、封面取景、原生业务内容展示、正常 MP4 Range 播放、长按临时倍速与恢复、HLS 播放与取消、字幕选择与样式调节、画中画会话保持以及文件整理预览与表单填充。最新完整证据与截图保存在 `verification/0.1.3/`。

0.1.2 修复 JAV 封面来源与取景、中文关注及任务展示、子页返回导航，并区分服务端文件不可读与设备解码失败。22 项 JVM 测试通过；5 项新增原生交互测试覆盖系统返回键、中文展示、封面像素裁切、正常 MP4/Range 播放和 404 失败关闭。首次模拟器运行被 System UI 无响应弹窗遮挡，清理系统弹窗后交互用例全部通过；最终复核结果见 `verification/0.1.2/`。用户指定影片的真实播放计划返回 404，仍需在电脑端排查具体文件记录，不计为播放通过。变更说明见 [RELEASE-0.1.2.md](RELEASE-0.1.2.md)。

0.1.1 修复馆藏分页与网页导航：真实服务只读核对 435 条，八页全部读取且无重复；Android 13 合成内容回归 2 项通过（完整滚动、失败重试、刷新、艺人作品与 JAV/标签入口）。JVM 测试共 17 项通过，Lint 0 错误。证据及截图保存在 `verification/0.1.1/`，变更说明见 [RELEASE-0.1.1.md](RELEASE-0.1.1.md)。以下保留 0.1.0 的原有验收记录，不代表全部功能已验收。

| 范围 | 结果 | 证据 |
|---|---|---|
| 调试 APK 与测试 APK | 构建成功 | `verification/build.txt` |
| Android Lint | 0 错误，警告详见报告 | `verification/lint.txt` |
| JVM 单元测试 | 13 项通过 | `verification/unit-tests/` |
| Android 13 模拟器原生交互 | 5 项通过 | `verification/instrumentation.txt` |
| 隔离合成 Peach 服务 | 65 项协议用例通过 | `verification/contract-results.json` |
| 用户授权真实服务 | 登录及 14 项只读读取通过 | `verification/real-read-results.json` |

JVM 覆盖认证 303、同源 Cookie、跨端口隔离、写冲突不重放、HTTP 错误和字段缺失、私有 CA 与主机名验证；手势状态机覆盖倍速恢复、拖动冲突、方向锁定与重复取消。

模拟器测试直接通过触摸事件触发长按，验证临时 2 倍速及松开恢复 1.25 倍；全屏与应用内小窗复用同一播放器；实际 HLS 播放片段成功；本地字幕轨道加载、字体和字号设置、后台中断恢复倍速；系统画中画进入和返回保持同一播放器及播放状态。其他实际 UI 流程已验证登录 → 馆藏 → 详情 → MP4/Range 播放 → 观看上报。素材均为 FFmpeg 合成色条与测试字幕。

已检查手机深色、模拟平板宽度与 1.3 倍字体。宽屏使用左侧导航栏和自适应封面网格。合成内容截图在 `verification/screenshots/`；它们不代表真实设备上的解码/HDR 验收。关注分组的主条目、版本及重复条目投影另有单元回归测试。

原生整理预览另有自动测试：真实调用隔离服务生成预览、显示可核对的返回清单，执行表单复用本次模板且保持未确认状态；测试不执行文件整理。执行与回滚仍未完成业务验收。

隔离协议用例包括馆藏分页搜索、详情、来源与任务查询、喜欢、评分、稍后看、画质目标、播放与观看累计、列表创建/读取/重命名/删除、业务偏好、空测试凭据撤销、播放计划、HLS、取消会话，以及无版本分组/缺失任务参数的预期拒绝。涉及写操作的脚本拒绝无测试标记的数据库或非回环服务。

真实服务验证仅创建登录会话和读取馆藏、媒体库、来源、提供方、任务、下载状态、关注、订阅、播放列表、统计、详情、字幕和时间轴。没有对真实馆藏执行整理、删除、凭据修改或观看上报；没有记录私有标题、Cookie、访问口令和响应正文。真实服务读取通过不能替代来源账号下载、播放器解码和写操作验收。

## 仍需完成

- 功能对照表目前按方法/路由清点，尚未穷尽网页各个按钮、隐藏状态与所有嵌套字段。高级维护功能采用原生结构化列表和表单，但并非全部已经完成逐页设计及业务验收。
- 外部来源与 115/PikPak 下载的提交、取消、后处理；真实关注视频、凭据有效/失效、限流与恢复，需要各自的可用测试账号和来源数据。
- 资料采集、图片选择与裁剪、整理预览/执行/回滚、重复项、垃圾清理、同步与修复，尚无每项全流程通过证据。
- 多版本正向分组、时间轴 sprite、字幕在线搜索、网络断开恢复和长时间资源释放，尚未逐项完成自动验收。现有测试不等同于这些项目通过。
- API 26 的编译兼容已经设置，Android 8 运行环境尚未安装；需要另行验证 API 26 的运行行为。当前模拟器为 API 33，不能替代 Android 8 实测。
- HDR、硬件解码、耳机切换、真实手机旋转与持续播放必须在手机测试。

电脑专属的服务器配置、服务器目录选择、Mac 自启、更新和卸载不计入安卓实现完成。APK 无真实服务器地址或口令；安装后需自行连接。

UI 树采集工具出现一次空节点异常，重试后截图与树导出完成；记录见 `verification/qa-tool-crash.txt`。该记录中的栈入口为 Android uiautomator Launcher。
