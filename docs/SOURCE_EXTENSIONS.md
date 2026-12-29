# Android 视频来源扩展 v1

扩展由用户自行侧载，没有内置下载器。安装后在「添加来源」确认包名和发布者提供的 SHA-256 证书指纹。扩展可以获知浏览请求和播放信息，请只连接可信来源。卸载或签名不一致时保留来源记录，阻止继续连接。移除来源前请先停止播放。设备码授权由扩展保管，移除来源不会撤销服务端授权。

## 最小示例

独立的 [测试图卡](../samples/source) 无网络、无账号，提供一个由 FFmpeg 生成的 10 秒静音 MP4。示例没有加入主工程的 Gradle 构建。使用 JDK 17、SDK 35 和启用 libx264 的 FFmpeg。

```sh
./gradlew -p samples/source assembleDebug
adb install -r samples/source/build/outputs/apk/debug/SourceSample-debug.apk
```

打开「添加来源」选择「测试图卡」，确认签名，打开详情并播放。预期只有首页，没有搜索和个人中心。安装其他扩展后可同时保留两个来源，二者应有独立的导航栈和进度。

## 发现与连接

每个包提供一个导出的 ContentProvider，authority 为包名加 `.media`，声明动作 `dev.njzy.purevideo.SOURCE`。宿主不加载外部代码。先从 manifest 读取如下元数据。

| 字段 | 约定 |
| --- | --- |
| source.version | 整数 1。其他版本不展示 |
| source.title | 1–40 字符的来源名称 |
| source.symbol | 可选的 24 单位单色矢量路径，支持绝对 M、L、C、Z 指令，最长 1024 字符 |
| source.accent | 可选的品牌色 |
| source.activation | 可选的 HTTPS 设备授权地址。缺省为免登录 |
| source.features | 逗号分隔的能力。search、shuffle、history、subscriptions、watchLater、report、direct、samples |

另提供同一动作、DEFAULT 类别的无界面 Activity，启动后立即结束。部分头显不允许第三方 Provider 冷启动。宿主仅在前台连接失败时用包名限定动作唤醒扩展。后台进度写回不启动 Activity。

首次连接时宿主记录包名和签名，后续每次访问重新核对。扩展应对敏感的 call 和 openFile 同时验证调用方包名、UID 和签名。示例没有任何敏感数据，仅导出固定图卡。不要把示例的开放权限用于需要登录的扩展。

## 与其他来源共用界面

- Android 扩展只生成自己的 `SourcePortalItem`，由 `buildSourcePortalItems` 与其他入口合并。卡片 ID 使用 `android:<包名>`，与 JS 插件提案中的 `plugin:<id>` 和 `plugin:manager` 分开。这个 ID 只用于界面。连接仍校验包名和证书，已有来源和账号记录无需迁移。
- 宿主把声明的能力转换为原生导航项。初始页面、顶部标签和键盘切换共用 `buildAllBrowseNavTabs`。个人栏按历史记录、订阅、稍后再看的顺序显示可用项，默认打开第一项。没有可用项时隐藏「我的」。
- 列表和详情复用原生组件。Android v1 只接受下文列出的数据和媒体传输方式，不执行插件脚本，也不要求安装 JS 运行时。

## 数据契约

所有 call 返回 Bundle，失败返回面向用户的 error。登录后的请求传入 scope，为扩展生成的 64 位小写十六进制不透明账号标识。免登录时为 public。不要把真实凭据、设备码或媒体 URL 写入日志。

- login 启动或轮询设备码，返回 code 或已授权的 scope。status 仅读取 scope，cancel 停止申请，forget 清除对应登录。
- browse 接受 id、filter 和 cursor。首页为 home，搜索为 q:关键词，个人中心为 me，频道为 channel:标识。个人中心按声明显示 history、subscriptions（含 channels 子页）和 watchLater。shuffle 表示首页可请求下一批，其他列表刷新当前页。
- browse 返回 json 字符串，包含 entries 数组，可选 cursor 和 profile（name、avatar）。每项包含 id、name，可附 art、subtitle、authorName、duration、progress。时间单位为毫秒。视频 id 为 1–128 位字母、数字、下划线或连字符。频道行设置 folder=true 和 channel: 前缀。图片使用 HTTPS。请控制单页大小，避免 Binder 事务过大。
- detail 接受视频 id，返回 json，包含同 id 的 hero 和推荐 entries。hero 可附 banner、authorAvatar、note、tags。宿主原生渲染单独的横滑推荐区。
- report 接受 id、positionMs，扩展自行转换为服务端单位。
- formats 接受 id。direct 返回 url，支持 HTTPS 或本扩展的 content://包名.media/media/标识。samples 返回 heights 整数数组，宿主在播放时选择清晰度。

## 样本传输

通过 openFile 只读打开 /v1/视频标识，参数 scope、height 和 startUs。Seek 以微秒位置重开管道，关闭读端即取消上次请求。生产者应限制并发、处理取消并对失败使用 closeWithError。协议版本和管道魔数分别标识来源接口及样本布局。

大端序，起始魔数 PVS2。标记 1、2 分别携带视频和音频格式，3、4 分别携带视频和音频样本，0 为正常结束。变长字段为 int32 长度加字节。格式包含 MIME、时长、宽高、帧率、采样率、声道、码率、缓冲大小、编码描述、可选 HDR 色彩信息与初始化数据。样本含 int64 微秒时间戳、单字节关键帧标志、变长载荷。精确字段顺序和上限见 [读取器](../app/src/main/java/dev/njzy/purevideo/core/source/extension/ExtensionMedia.kt) 与 [契约测试](../app/src/test/java/dev/njzy/purevideo/core/source/extension/ExtensionMediaTest.kt)。当前管道要求一条视频和一条音频轨道。

### 缓冲与回收

宿主负责播放缓冲。扩展样本管道点播的前向缓冲目标为 25–30 秒，实际长度还受码率、堆预算和分片边界影响。起播、卡顿恢复和后向缓冲沿用影院策略。直播、直连地址及其他来源保持原有设置。

扩展应在管道写入被阻塞时暂停预取，避免在两个进程里各保存一份长时间的播放数据。验证时同时采样宿主和扩展的 PSS，并分别记录 Java 堆、原生堆和图形内存。请用同一视频和播放位置对照，记录缓冲时长、Seek 结果与实际解码画质。
