# 技术架构

## 1. 工程决策

采用 Kotlin、Compose / Material 3、ViewModel、Coroutines / Flow、Room、DataStore、WorkManager。最低 Android 10 / API 29，compileSdk / targetSdk 为36，构建与依赖版本定义在 Gradle 配置中。

物理结构采用两个模块：Android `app` 与纯 Kotlin/JVM `engine`。这个边界隔离项目最重要的计算逻辑，支持快速离线回放与测试；页面按包组织，后续根据规模再拆模块。

`app` 依赖 `engine`；`engine` 只依赖 Kotlin/JVM 与标准时间模型，独立于 Android Context、Room 和 Compose。采用构造函数注入与应用级组合入口，首版手动装配。

## 2. 目录职责

| 目录 | 责任 |
| --- | --- |
| `app/src/main/kotlin/io/github/goooseby/tickmark/app` | 应用入口、依赖装配、ViewModel与组件导航入口 |
| `app/src/main/kotlin/io/github/goooseby/tickmark/data` | Room实体与DAO、使用事件采集、应用信息、同步、备份恢复 |
| `app/src/main/kotlin/io/github/goooseby/tickmark/data/report` | 页面和组件共用的事务快照与设备区间投影 |
| `app/src/main/kotlin/io/github/goooseby/tickmark/ui` | Compose页面、日周报表、图表、标注、设置与导航 |
| `app/src/main/kotlin/io/github/goooseby/tickmark/update` | GitHub版本检测、下载、校验与系统安装 |
| `app/src/main/kotlin/io/github/goooseby/tickmark/widget` | Glance桌面组件、图形、快照发布与刷新 |
| `app/src/main/kotlin/io/github/goooseby/tickmark/worker` | 补采与保留策略执行 |
| `engine/src/main/kotlin/io/github/goooseby/tickmark/engine/model` | 标准化事件、区间、质量与来源 |
| `engine/src/main/kotlin/io/github/goooseby/tickmark/engine/session` | 状态机、检查点、会话重建 |
| `engine/src/main/kotlin/io/github/goooseby/tickmark/engine/analytics` | 并集、切分、设备投影与应用分类统计 |
| `engine/src/test` | 合成序列回放和性质测试 |
| `app/src/androidTest` | Room 迁移、系统接入与关键操作验证 |

## 3. 数据流

系统适配器读取 UsageEvents，转换为标准事件。Repository 对事件去重、匿名化并入库，engine 重建会话与设备区间，Room 在同一事务内更新发生变化的派生记录。Repository 发布 Flow，Compose 渲染不可变 UI 状态。

页面先显示本地数据库快照，前台采集随后异步更新。日、周和自定义区间的设备统计只投影相交区间，并保留跨区间的未使用起点。近期已成功采集时，10 秒内重复回前台会合并自动刷新；手动刷新立即执行。首次历史导入与耗时的手动刷新显示顶部进度。

## 4. 数据模型

| 模型 | 关键字段与约束 |
| --- | --- |
| RawUsageEvent | source、timestamp、type、packageName?、className?、instanceId?、sourceOrder、multiplicity、bootEpoch |
| UsageSession | id、packageName、start、end?、quality、endReason、algorithmVersion；完整会话跨日保留 |
| DeviceInterval | start、end?、screenState、keyguardState、quality、bootEpoch；状态组合允许 unknown |
| CoverageInterval | start、end、queryStatus、evidenceStatus、reason、source |
| DailyDeviceSummary | localDate、zoneId、metricVersion、observedDuration、inferredDuration、unlockCount、coverage、sourceRevision |
| DailyAppSummary | localDate、zoneId、packageName、duration、startCount、quality、sourceRevision |
| AppMetadata | packageName、lastKnownName、appCategory、defaultPurpose、displayHidden、metadataStatus |
| CaptureRule | packageName、mode、effectiveFrom；隐私排除名单本身为本地配置 |
| PurposeAnnotation | id、start、end、purposeId、createdAt、updatedAt；用途区间互斥 |
| ReviewNote | id、start、end、text、createdAt、updatedAt；备注允许重叠 |
| Purpose | id、name、color、sortOrder |
| SyncCheckpoint | source、lastCommittedQueryEnd、replayAnchor、stateSnapshot、algorithmVersion |

高频区间查询为开始/结束时间及包名建立适当索引。日摘要使用复合键，避免不同时区或版本互相覆盖。个人备注与手动用途作为原始用户数据，聚合缓存可重建。

分类修改、规则修改、时区修改、算法升级分别产生数据修订版本；相关缓存失效后重算。超出原始事件保留期时，从既存会话能完成的投影继续计算，其余保留历史版本并标明范围。

## 5. 系统接入

- 通过 AppOps 与实际查询结果共同判断状态，区分授权关闭、设备启动后尚未首次解锁、查询失败与有效空结果。
- 授权撤销后历史照常可读，采集暂停；恢复时补采可用区间。
- WorkManager 唯一周期任务负责可延迟补采。厂商后台限制用采集健康信息提示；电池优化豁免留为针对实际问题的可选操作。
- 首版无常驻前台服务、AccessibilityService、VPN、root 接入或高频轮询。未来实时提醒另作架构决策。
- 应用信息读取遵守包可见性，优先声明必要的定向 queries；NameNotFound 等结果归为信息不可用，只有可靠安装信息才展示已卸载。
- 通知仅在用户开启提醒时申请；备份通过 Storage Access Framework 操作用户选择的文件。
- 使用记录默认留在本机。更新客户端单独访问 GitHub，自动检查默认关闭。跨设备同步由用户登录后显式开启，Android 只上传经过隐私过滤的本机数据；上传调度与本地采集分离。关闭系统自动备份相关通道，导出与分享显式触发。签名、下载与安装边界见 [更新与发布](08-updates.md)，同步边界见 [跨端同步接入](15-cross-device-sync.md)。

## 6. 异常与性能

同步 I/O 在后台调度，算法运行在计算调度器；同设备同步串行，事务按有限区间提交。失败保留旧缓存与水位，显示最后成功同步时间。

时间修改导致乱序、时间回退时，将受影响记录隔离为待确认区间；原始事件仍保留，避免负时长。启动周期与采集时的墙钟/单调时钟锚点用于本应用可观察范围内的诊断。

性能目标待首轮真机建立基线：本地单日首屏可快速交互、长时间线分页流畅、应用关闭时无持续高频任务。后续记录真实冷启动、90 天数据库大小与补采耗时，再给出预算。
