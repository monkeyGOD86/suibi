# 随笔

一款本地优先的 Android 随笔应用，包名为 `com.zhaizonghe.suibi`。支持 Android 8.0（API 26）及以上系统，编译与目标 SDK 均为 37。

## 日常使用

- 点底部悬浮胶囊中的「随笔」或「设置」切换页面，滑块会移到选中项。「写随笔」按钮位于胶囊右上方。
- 在「随笔」页按标题或正文搜索。置顶记录排在最前，同组按更新时间倒序。点卡片右上角的「⋮」菜单可置顶、取消置顶或删除。
- 普通左滑不会删除随笔。长按卡片，看到卡片轻抖并出现红色描边和「左滑删除」后，松手再向左滑动约半张卡片即可删除。点按卡片或其他区域、等待约 4 秒都能取消待删除状态。一次只能解锁一张卡片。删除后可点底部提示中的「撤销」恢复。
- 点「写随笔」开始记录，支持无标题随笔和纯图片随笔。可多选照片或拍照。图片在正文下方纵向排列，按内容区宽度等比显示。过高的竖图会完整缩放到屏幕高度的约 70% 以内。点图片可全屏查看、双指缩放和平移，点右上角的「×」可移除单张。
- 停止输入约 800 毫秒后自动保存，切至后台或离开编辑器时也会尝试保存。浏览、置顶不改变更新时间。没有文字和图片的新随笔不会入库。清空已有内容后退出，可选择恢复上次保存的内容或删除整篇。
- 定位后点「天气」获取当时的温度、天气、湿度和风速。已授权时，新建随笔会自动尝试定位和查询天气。移除地点会同时移除天气。分享使用系统分享面板，仅发送文字和时间、地点、天气。
- 「设置」可切换五种主题色、系统动态取色、深浅模式和卡片、极简列表、手账纸感三种风格。动态取色在 Android 12 以下回退到紫色。

## 构建和测试

准备 JDK 17 或兼容的更高版本、Android SDK Platform 37、对应构建工具和可访问的依赖仓库或完整的本地依赖缓存。通过 `ANDROID_HOME` 或本机 `local.properties` 的 `sdk.dir` 指定 SDK 路径。

在包含 Gradle Wrapper 的工程根目录运行以下命令。

```sh
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest
```

若工程副本未附带 `gradlew`，可使用已安装的兼容 Gradle 执行 `gradle assembleDebug` 和 `gradle :app:testDebugUnitTest`。骨架中的 `build-apk.sh` 适用于已按该脚本路径配置的机器。调试包默认输出到 `app/build/outputs/apk/debug/app-debug.apk`。

项目沿用现有版本目录和 AGP 内置 Kotlin 支持。纯 JVM 测试位于 `app/src/test`，覆盖 WMO 天气码、相对时间边界、时区和日期格式。测试不调用 Android 的 JSON 实现。

## 架构

- `SuibiApplication` 通过 `AppContainer` 创建并共享数据库、仓库和服务。单个 `MainActivity` 使用边到边布局。
- `ui/` 中的 `SuibiViewModel` 和它持有的 `EditorController` 通过 StateFlow 提供页面和编辑状态。Compose 按生命周期收集状态，界面通过事件函数提交操作。底部滑块、编辑页和返回行为由状态控制。保存通过互斥锁串行执行，避免首次插入期间重复创建记录。
- `ui/screens`、`ui/components` 和 `ui/theme` 分别包含页面、复用组件和 Material 3 外观。Coil 3 读取私有图片。
- `data/` 中的 `NoteRepository` 管理 Room 版本 1 数据库 `suibi.db` 和 `filesDir/images/`。图片保留原始内容，文件名使用随机 UUID，Room 通过转换器保存文件名数组。删除或替换后失去引用的文件在下次进程首次访问仓库时清理，以支持撤销。外观由 `SettingsRepository` 写入 Preferences DataStore。
- `LocationService` 使用系统定位服务和地名反查，定位等待约 12 秒，必要时尝试最近两分钟的定位。地名查询超时或失败则显示经纬度。`WeatherService` 使用 HTTPS、HttpURLConnection 和 org.json 查询 Open-Meteo。网络及文件操作放在 IO 调度器上。
- `util/` 包含无 Android 依赖的时间格式化和天气码映射。

## 权限与隐私

- 仅在用户点「定位」并阅读说明后申请前台粗略和精确位置权限。只授予大致位置也能使用。拒绝或关闭系统定位不会影响文字和照片记录。可在系统应用设置中撤销授权。
- `INTERNET` 用于查询 [Open-Meteo 天气](https://open-meteo.com/)，请求包含坐标。系统 Geocoder 可能使用网络反查地名。随笔正文和照片不会发送给天气服务。
- Photo Picker 在不支持的系统上由 AndroidX 回退到系统选择器。拍照委托系统相机，FileProvider 仅暴露私有缓存下的 `camera/`，成功后将照片复制进私有图片目录。无需存储、媒体库或相机权限。
- 已关闭应用自动备份，并在备份规则中排除数据库和私有文件。卸载或清除应用数据会丢失本地记录，请提前主动导出。导出目的地由系统文件选择器决定，可以是本机或用户选择的云存储。

## 备份格式与恢复

在「设置」中使用系统文档框架（SAF）的 CreateDocument 或 OpenDocument。文件名默认为 `suibi-backup-yyyyMMdd-HHmm.zip`。备份为未加密 ZIP，保留地点、天气以及照片原文件中可能存在的拍摄信息，请妥善保管。

| 条目 | 内容 |
| --- | --- |
| `notes.json` | UTF-8 JSON 对象，含 `format`（`suibi`）、`version`（整数 1）、`exportedAt`、`count`、`notes` 数组 |
| `images/<文件名>` | 所有引用图片的原始字节，同名只保存一份 |

每篇记录包含 `id`、`title`、`body`、`imageNames`、`createdAt`、`updatedAt`、`pinned`、`latitude`、`longitude`、`placeName`、`weatherText`、`weatherCode`、`temperatureC`、`humidity` 和 `windSpeed`。时间为 Unix 毫秒，湿度单位为百分比，风速为千米每小时。缺失的地点和天气字段以 JSON 空值保存。外观设置不随备份迁移。

导入先在私有缓存中读取 ZIP，核对版本、数量、字段、条目路径、大小、CRC 和图片引用，检查图片尺寸并分配新文件名。请预留压缩包和解压图片所需的空间。通过校验后可选择合并或覆盖。合并会追加全部记录，不按内容去重。覆盖需再次确认，清空与写入在同一 Room 事务内完成。两种方式均重新生成本地记录 ID，保留原时间、置顶状态和图片顺序。

单张图片上限为 100 MiB，单篇记录的文本与图片文件名估算上限为 1,500,000 字节。单份备份允许最多 20,000 张图片、16 MiB 的 JSON 和 2 GiB 的解压总量。超过限制时操作会报错，不会截断随笔。
