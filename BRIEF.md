# 随笔（Suibi）Android 应用开发简报

你要在当前目录的现有 Android 工程骨架上，写出一个完整、可编译、可日常使用的随笔记录应用。
工程骨架（Gradle 配置、版本目录、Manifest、图标、主题资源、MainActivity 占位）已经搭好，不要改动构建配置和依赖版本，不要新增任何依赖。

## 环境与约束（重要）

- 包名 `com.zhaizonghe.suibi`，minSdk 26，compileSdk/targetSdk 37。
- Kotlin + Jetpack Compose + Material 3，AGP 9.5.3（Kotlin 支持内置，没有 kotlin-android 插件），Kotlin 2.4.21，Compose BOM 2026.09.00。
- 可用依赖仅限 `gradle/libs.versions.toml` 里已声明的：core-ktx、activity-compose、Compose UI/Material3/material-icons-extended、lifecycle-viewmodel-compose、lifecycle-runtime-compose、Room runtime/ktx/compiler(KSP)、DataStore Preferences、Coil 3 (io.coil-kt.coil3:coil-compose)、kotlinx-coroutines-android、JUnit。
- 没有 navigation-compose、没有 Play Services、没有 Retrofit/Gson/kotlinx-serialization。导航用状态管理手写；网络用 HttpURLConnection + org.json；定位用 LocationManager + Geocoder。
- 你的沙盒没有网络，Gradle 无法下载依赖，所以不要运行 Gradle 构建。写完代码后仔细自查：import 是否存在、API 是否与上述版本匹配、Compose Material3 API 用法是否正确（注意 Material3 近版本 API：如 TopAppBar 需要 @OptIn(ExperimentalMaterial3Api::class)，SwipeToDismissBox、ModalBottomSheet、SearchBar 等）。
- Coil 3 的 AsyncImage 在 `coil3.compose.AsyncImage`。
- 所有用户可见文案用中文，尽量放 strings.xml（动态拼接的除外）。
- 严格遵循 Google Android 开发规范：Material 3 设计、edge-to-edge、状态提升、单向数据流、ViewModel + StateFlow、Repository 模式、Room 持久化、DataStore 存设置、无障碍（contentDescription、48dp 最小触控目标）、权限按需申请并说明理由、Photo Picker 选图（不申请存储权限）、SAF 导入导出（不申请存储权限）。

## 功能需求

### 1. 随笔列表（主页）
- 卡片列表：标题（无标题时显示正文首行）、正文摘要、首图缩略图（有图时）、时间、地点/天气小字、置顶标记。
- 搜索（标题+正文）；置顶优先、其余按更新时间倒序。
- 左滑删除 + Snackbar 撤销；长按或菜单置顶/取消置顶。
- 大号 FAB「写随笔」，空状态有友好提示。
- 底部导航：随笔 / 设置 两个 Tab（Material3 NavigationBar）。

### 2. 编辑/查看随笔
- 标题输入、正文多行输入（占主要空间，触屏友好，字号舒适）。
- 嵌入图片：Photo Picker 多选 + 拍照（TakePicture + FileProvider，需在 Manifest 注册 provider 并加 file_paths.xml）；图片复制到应用私有目录 filesDir/images，数据库只存相对文件名；编辑页图片网格可删除单张；点击图片全屏查看，支持双指缩放（transformable）。
- 时间：自动记录创建/更新时间并展示（yyyy年M月d日 HH:mm 格式，相对时间如「3小时前」用于列表）。
- 定位：一键获取当前位置（运行时权限申请，含拒绝后的友好提示），反地理编码得到地名（Geocoder，拿不到就显示经纬度），可手动清除；保存经纬度+地名。
- 天气：基于定位调用 Open-Meteo 免费 API（https://api.open-meteo.com/v1/forecast?latitude=..&longitude=..&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m&timezone=auto），解析当前温度/天气状况（WMO code 映射中文+图标）/湿度/风速并随随笔保存；无定位时提示先定位；网络失败友好报错不崩溃。
- 新建随笔时若已授权定位，自动尝试获取定位+天气（不阻塞编辑）。
- 保存/自动保存策略合理：有内容变更才更新 updatedAt；空随笔不保存。
- 分享纯文本（标题+正文+时间地点天气）。

### 3. 导出 / 导入（一键）
- 导出：SAF CreateDocument 生成 zip（文件名 suibi-backup-yyyyMMdd-HHmm.zip），内含 notes.json（全部随笔字段+图片文件名列表+导出元信息/格式版本）与 images/ 下图片文件。
- 导入：SAF OpenDocument 选择 zip，校验格式；弹窗选择「合并导入」或「覆盖现有」；图片复制进私有目录并处理重名（生成新文件名）；完成后提示导入条数；格式错误友好报错。
- 导入导出在 IO 线程执行，有进度/结果反馈。

### 4. UI 风格与主题切换（设置页，DataStore 持久化，重启保留）
- 主题色：至少 5 种种子色（紫/蓝/青绿/橙/粉）+ 动态取色（Android 12+ dynamic color，不支持时回退默认）。
- 深色模式：跟随系统 / 浅色 / 深色。
- UI 风格：至少 3 种可切换且肉眼可辨：①卡片风（圆角卡片+阴影）②极简列表（无卡片、分割线、紧凑）③手账纸感（暖色纸面背景、衬线标题字体、大圆角、图片带白边相框感）。风格影响列表与编辑页的容器/圆角/字体/背景。
- 设置页同时放导出/导入入口、随笔总数统计、关于（版本、数据仅存本地说明）。

### 5. 数据与架构
- Room：NoteEntity（id 自增、title、body、imageNames 存 JSON 数组字符串或 TypeConverter、createdAt、updatedAt、pinned、latitude、longitude、placeName、weatherText、temperatureC 等天气字段），DAO 用 Flow，数据库版本 1。
- Repository 封装 DAO 与图片文件操作；SettingsRepository 封装 DataStore。
- ViewModel 暴露 StateFlow<UiState>，事件函数处理用户操作；手动依赖注入（Application 里建 AppContainer），不用 Hilt。
- 定位与天气各封装成 service 类（suspend 函数，withContext IO，超时控制）。

### 6. 其他
- 触屏友好：按钮/列表项触控区 ≥48dp，FAB 大，编辑页底部工具栏（加图/拍照/定位/天气）大图标按钮带文字标签。
- 适配深色模式与字体缩放，不写死颜色（用 MaterialTheme.colorScheme），纸感风格的暖色也要有深色变体。
- 写 README.md：功能、架构、构建方式（./gradlew assembleDebug）、权限说明、备份格式说明。
- 加少量纯 JVM 单元测试（app/src/test）：WMO 天气码映射、相对时间/日期格式化。不要用 org.json 写测试（JVM 无此库）。
- 代码组织：data/、ui/（screens/components/theme）、util/ 分包，文件不要过大，命名清晰，注释适量中文。

完成后输出一份简短报告：创建/修改了哪些文件、架构概览、你自查时发现并处理的风险点。不要尝试运行 Gradle。
