# EasyDeploy 界面重设计实施计划



- 日期：2026-12-11

- 状态：视觉方向与交互方案已确认，待开发实施

- 代码基线：`main@478aa38`

- 实施分支：`feat/ui-redesign`

- Figma：[<u>EasyDeploy · Desktop UI Redesign</u>](<u>https://www.figma.com/design/PFdRhjXhGBT08uhUF4vch6</u>)

- 技术边界：Spring Boot + JavaFX 21 原生控件、布局和 CSS；默认浅色主题；简体中文和英文



## 1. 设计交付基线



Figma 已验证包含 61 个变量、9 组文字样式、83 个组件和 42 条原型交互。页面结构受 Starter 计划限制，合并为：



| Figma 页面 | 节点 ID | 内容 |

|---|---|---|

| 00 Foundations | `0:1` | 色彩、字体、间距、圆角、密度、响应式规则 |

| 01 Components & States | `3:2` | 通用组件、图标、连接测试、通道、空/加载/失败状态 |

| 02 Key Screens | `3:3` | 主窗口、管理、表单、弹窗和核心原型 |



### 1.1 关键画面



| 画面 | Figma 节点 | 本地设计稿 |

|---|---|---|

| 主窗口默认 / 可发布 | `9:283` / `9:7` | [<u>默认</u>](<u>main-workspace-default.png</u>) / [<u>可发布</u>](<u>main-workspace-ready.png</u>) |

| 部署确认 | `17:1466` | [<u>PNG</u>](<u>deployment-confirmation.png</u>) |

| 部署中 / 成功 / 部分失败 / 失败 | `17:140` / `17:473` / `17:804` / `17:1135` | [<u>进行中</u>](<u>main-deploying.png</u>) / [<u>成功</u>](<u>main-success.png</u>) / [<u>部分失败</u>](<u>main-partial-failure.png</u>) / [<u>失败</u>](<u>main-failure.png</u>) |

| 服务器管理 | `10:92` | [<u>PNG</u>](<u>server-management.png</u>) |

| 新增服务器：连接 / 部署与钩子 | `11:112` / `11:180` | [<u>连接</u>](<u>server-edit-connection.png</u>) / [<u>部署与钩子</u>](<u>server-edit-deployment-hooks.png</u>) |

| 编辑服务器及凭证保留 | `27:360` / `27:430` | [<u>PNG</u>](<u>server-edit-saved-credentials.png</u>) |

| 仓库管理 | `18:298` | [<u>PNG</u>](<u>repository-management.png</u>) |

| 新增 / 编辑仓库 | `18:404` / `18:439` | Figma 内查看 |

| 备份记录 | `19:327` | [<u>PNG</u>](<u>backup-records.png</u>) |

| 回滚影响与差异 | `19:430` | [<u>PNG</u>](<u>rollback-impact-diff.png</u>) |

| 回滚确认 / 结果 | `19:511` / `19:525` | [<u>确认</u>](<u>rollback-confirmation.png</u>) |

| 导入预览 / 导入进行中 | `21:345` / `21:461` | [<u>预览</u>](<u>server-import-preview.png</u>) |

| 导出凭证提醒 | `21:403` | Figma 内查看 |

| 新主机指纹 / 指纹变更 | `21:415` / `21:434` | [<u>指纹变更</u>](<u>host-fingerprint-changed.png</u>) |

| 未保存退出 | `21:450` / `27:498` | Figma 内查看 |

| 核心任务流程 | `22:370` | [<u>PNG</u>](<u>core-task-flows.png</u>) |

| 空、加载和失败状态 | `6:161` | [<u>PNG</u>](<u>empty-states.png</u>) |



### 1.2 核心组件



- 主按钮 / 次按钮 / 危险按钮：`4:118` / `4:131` / `4:157`

- 默认输入框 / 错误输入框：`4:171` / `4:187`

- 成功 / 警告 / 错误标签：`4:193` / `4:196` / `4:199`

- 服务器选择表格：`6:25`

- 成功 Toast：`6:66`

- 危险确认弹窗：`6:88`

- 日志面板：`6:97`

- 测试中 / 配置已修改：`6:119` / `6:128`

- 跳板机 / Agent 配置：`6:143` / `6:152`

- 无仓库 / 无服务器：`22:7` / `22:13`



## 2. 目标与设计原则



整体定位为现代、专业、克制、可信赖的开发者桌面工具。



- 保持高信息密度，主窗口继续使用双栏工作区。

- 中性色承载结构，蓝绿色仅用于主操作、当前选择和焦点。

- 状态统一使用“图标 + 文字 + 语义色”，不单独依赖颜色。

- 浏览、编辑、用于部署和最终发布是显式且可区分的动作。

- 默认展示 SFTP 直连；跳板机、Agent 和钩子渐进披露。

- 异步状态真实，输入不丢失，失败可恢复，过期结果不得覆盖新状态。

- 成功反馈尽量非阻断；安全、未保存和不可恢复操作使用模态确认。

- 所有效果必须能通过 JavaFX 21 原生控件、布局和 CSS 实现。



约束：



- 保留现有 SSH、Agent、部署、备份和凭证加密领域模型；只有事务、结果聚合和影响模型需要按本计划补强。

- 连接状态仅来自用户主动测试，不表达持续在线状态。

- 继续使用现有 `Messages` 与 i18n 资源，不引入新的 UI 框架或 CSS 运行时。



## 3. 现状问题与优先级



以下行号基于 `main@478aa38`。



### P0：先消除数据和部署风险



| 问题 | 证据 | 目标行为 |

|---|---|---|

| 保存或导入仓库隐式切换当前仓库 | `RepoEditDialog.java:297`、`RepoImportExport.java:487`、`MultiRepoManager.java:62` | 保存、编辑和导入与切换分离，只有显式动作切换工作区 |

| 服务器与钩子保存不是原子操作 | `HostHookConfigStore.java:36`、`HostEditDialog.java:602` | 主机和钩子同事务提交；失败保留表单，不显示整体成功 |

| 发布缺少最终确认和聚合结果 | `MainFrame.java:244`、`MainFrame.java:251` | 使用部署计划快照，按服务器呈现结果，只重试失败目标 |

| 回滚确认影响不完整 | `EasyBackupMenu.java:112` | 分别说明覆盖与新增文件删除，零选择禁用，返回逐文件结果 |

| 主窗口无法可靠适配 1280×720 | `MainFrame.java:122`、`MainFrame.java:160` | 移除按 1500×1000 写死的约束，使用响应式布局和完整窗口缩放 |



### P1：降低配置成本并统一反馈



- 保存时只报告首个校验错误：`HostEditDialog.java:665`。改为全量校验、页签错误计数和首个错误聚焦。

- 测试连接不可取消：`HostConnectionTester.java:15`。使用 `Task`、取消令牌和底层会话关闭。

- 保存、导入、删除缺少可信的进行中状态；成功和失败大量依赖模态 Alert。

- 刷新遮罩只有 Spinner，失败后缺少就地重试：`MainFrame.java:214`、`MainFrame.java:437`。

- 日志可编辑、无级别过滤和结构化状态：`EasyDeployLogPan.java:35`。

- 表格存在英文列名、原始布尔值、长路径和固定宽度问题。

- 蓝色、紫色、绿色等内联样式并存：`EasyTableStyles.java:27`、`HostImportExport.java:372`。

- 多个控件移除焦点色：`EasyCommitLogPan.java:42`、`EasySearchPane.java:25`、`EasyDeployLogPan.java:38`。

- 指纹和危险操作使用通用确认按钮：`HostKeyTrustDialog.java:50`、`EasyHostSettingMenu.java:485`。

- 仓库和凭证编辑仍会解密回填密码：`RepoEditDialog.java:127`。统一为“已保存，不修改则保留”。



### P2：提升熟练用户效率



- 发布与仅打包等宽，主操作层级不足：`MainFrame.java:187`。

- 搜索缺少语法帮助、快捷清除和错误说明。

- 双击、右键、复制路径、打开导出目录等效率操作不统一。

- 大差异文件逐行创建节点并使用 LCS 矩阵：`EasyDiffDialog.java:300`、`EasyDiffDialog.java:535`，需要控制内存和渲染成本。



## 4. 类级改造映射



| 范围 | 现有类 | 改造重点 |

|---|---|---|

| 主窗口 | `MainFrame` | 响应式根布局、部署计划、结果状态、固定发布操作 |

| 标题栏与仓库切换 | `EasyMenuPan`、`RepoSwitcher` | 完整窗口控制、长路径省略、显式仓库切换 |

| 提交与文件 | `EasyCommitLogPan`、`EasyCommitFileListPan`、`EasyLocalFileListPan` | 统一表格样式、选择状态、空状态、路径 Tooltip |

| 部署目标 | `EasyServerHostPan` | 复选与行选择分离、按环境保留稳定 ID 选择、目标摘要 |

| 日志 | `EasyDeployLogPan` | 结构化日志、虚拟化列表、级别过滤、复制和自动滚动 |

| 服务器管理 | `EasyHostSettingMenu` | 三栏主从布局、窄窗口详情侧栏、就地反馈 |

| 服务器表单 | `HostEditDialog` | 全量校验、异步测试和保存、五类测试状态、未保存保护 |

| 连接测试 | `HostConnectionTester` | `Task` 取消、进度、过期结果保护、会话关闭 |

| 主机与钩子持久化 | `HostDAO`、`HostHookConfigStore` | 主机与钩子事务、异常传播、失败恢复 |

| 仓库管理与表单 | `EasyRepoSettingMenu`、`RepoEditDialog`、`RepoImportExport` | 保存与切换分离、凭证保留、导入校验和结果明细 |

| 备份与回滚 | `EasyBackupMenu`、`EasyBackupManager` | 影响文件、差异、逐文件结果、失败重试 |

| 安全弹窗 | `HostKeyTrustDialog`、`BaseSettingDialog` | 明确按钮文案、取消默认焦点、完整指纹和安全恢复 |

| 全局主题 | `EasyTableStyles`、`UIConstant` | 迁移到统一 CSS、语义样式类和尺寸常量 |



建议新增的小粒度 UI 类型：



- `EasyTheme`：统一加载样式表和共享样式类。

- `UiMetrics`：集中控件、表格、间距和断点常量；也可以合并进 `UIConstant`。

- `DeploymentPlan`：不可变部署确认快照。

- `DeploymentUiModel`：保存任务及逐服务器状态，供按钮、摘要和日志共同绑定。

- `UiOperation`：封装 `Task` 的进度、取消、完成和过期回调处理。

- `EasyToast`、`EasyConfirmDialog`：复用非阻断反馈与安全确认模式。



## 5. 设计变量与 CSS 映射



### 5.1 核心变量



| 语义 | 值 |

|---|---|

| 品牌主色 | `#0F766E` |

| 主色悬停 / 按下 | `#0B615B` / `#084E49` |

| 应用背景 / 表面 | `#F4F7F9` / `#FFFFFF` |

| 次级表面 / 悬停 | `#F8FAFC` / `#F0F4F7` |

| 默认边框 / 强边框 | `#D7E0E7` / `#B7C4CF` |

| 主文字 / 次文字 | `#17242E` / `#536575` |

| 禁用文字 | `#96A3AF` |

| 成功 / 警告 / 错误 / 信息 | `#18794E` / `#A15C07` / `#B42318` / `#2563A8` |

| 控件高度 | 32px，紧凑控件 28px |

| 表头 / 表格行 | 32px / 36px；主窗口目标服务器可使用 48px 双行单元格 |

| 圆角 | 控件 5px、面板 8px、弹窗 10px |

| 间距 | 4 / 8 / 12 / 16 / 20 / 24 / 32px |

| 焦点 | 2px 清晰焦点环，鼠标目标至少 32×32px |



字体：



- Figma：中文 `Noto Sans SC`、英文 `Inter`、技术数据 `JetBrains Mono`。

- JavaFX：`Segoe UI / Microsoft YaHei UI / PingFang SC` 系统回退。

- 等宽数据：`JetBrains Mono / Consolas / Menlo / Monaco / monospace`。



建议新增 `easy-deploy-app/src/main/resources/ui/easy-deploy.css`。JavaFX 使用 looked-up colors 和语义样式类，示意：



```css

.root {

 -ed-accent: #0F766E;

 -ed-bg-app: #F4F7F9;

 -ed-surface: #FFFFFF;

 -ed-text: #17242E;

 -ed-error: #B42318;

}



.button {

 -fx-min-height: 32px;

 -fx-background-radius: 5px;

 -fx-border-radius: 5px;

}



.button.primary {

 -fx-background-color: -ed-accent;

 -fx-text-fill: white;

}



.button:disabled {

 -fx-background-color: #EDF1F4;

 -fx-text-fill: #96A3AF;

 -fx-opacity: 1;

}



.text-field:error {

 -fx-border-color: -ed-error;

 -fx-border-width: 2px;

}



.mono {

 -fx-font-family: "JetBrains Mono", "Consolas", "Menlo", "Monaco", "monospace";

}

```



实施约定：



- `primary / secondary / danger` 表示操作层级。

- `success / warning / error / info` 使用自定义 `PseudoClass` 表示状态。

- 表格行统一使用 CSS `:hover`、`:selected`、`:focused`，不再通过鼠标事件拼接内联样式。

- 禁用状态不能只降低透明度，附近说明或 Tooltip 必须解释启用条件。



## 6. 状态模型与异步契约



### 6.1 连接测试



```text

UNTESTED / TESTING / SUCCESS / FAILED / MODIFIED

```



- 点击测试时保存配置快照并递增测试代数。

- 连接字段变化立即使旧结果失效；路径和钩子变化不影响连接测试结果。

- 取消测试同时取消 JavaFX `Task` 并关闭底层 SSH/Agent 会话。

- 回调先检查代数，再更新 FX Application Thread 上的状态。

- 测试失败仍允许保存离线配置；测试中禁止重复测试和保存。



### 6.2 部署



```text

DeploymentUiState:

NOT_READY / READY / CONFIRMING / RUNNING

SUCCESS / PARTIAL_FAILURE / FAILURE



HostDeploymentState:

QUEUED / PRE_HOOK / BACKUP / UPLOADING / POST_HOOK

SUCCESS / WARNING / FAILED

```



`DeploymentPlan` 至少包含：



- 仓库稳定 ID 和仓库根目录快照。

- 提交 ID、文件本地路径和转换后的远程路径。

- 环境、目标主机稳定 ID、通道、部署根目录和备份目录。

- 增量同步、前置/后置钩子和超时配置。

- 计划创建时间和用于过期校验的修订号。



约束：



- 文件或目标变化使待确认计划失效，必须重新查看摘要。

- 监听器在成功、失败和异常路径都正确移除。

- 部分失败不自动回滚成功服务器。

- 重试只使用失败主机；再次发布必须生成新计划和新任务 ID。



### 6.3 回滚



- 影响项区分 `OVERWRITE` 与 `DELETE_NEW_FILE`。

- 未选择文件时禁用回滚。

- 确认页显示目标服务器、备份任务、覆盖数、删除数及是否创建新备份。

- 结果按文件记录成功、失败原因和可重试状态。

- 失败重试仅包含失败文件，已成功文件保持原结果。



### 6.4 操作反馈



| 操作 | 进行中 | 成功 | 失败 |

|---|---|---|---|

| 测试连接 | 通道说明、不确定进度、取消测试 | 内联成功时间 | 字段附近或状态区原因与重试 |

| 保存 | 固定尺寸加载按钮，防止重复提交 | 选中对象并 Toast | 保留全部输入，错误不被后续 Toast 清除 |

| 删除 | 对象保持可见，按钮进度 | 移除对象并 Toast | 保留对象与选择，提供重试 |

| 导入 | 逐条进度和当前对象 | 新增/跳过/失败汇总及明细 | 可访问错误详情，已写入结果真实呈现 |

| 部署 | 当前步骤、逐服务器状态、日志 | 成功数、备份入口 | 部分失败或失败原因、失败目标重试 |

| 回滚 | 当前文件和逐文件结果 | 成功文件清单 | 失败文件清单及单独重试 |



## 7. 响应式、国际化和可达性



### 7.1 主窗口



- 根布局使用 `BorderPane`，中央使用横向 `SplitPane`。

- 默认分隔位置约 `0.64`；1280 宽度下约 `0.62`，右栏最小约 380px。

- 左侧三个区域使用纵向 `SplitPane`，允许调整提交、文件和本地更改高度。

- 右侧按“目标服务器 → 部署摘要 → 日志 → 固定发布操作”组织。

- 小于 1360px 时隐藏完整仓库路径，日志默认压缩到 120–160px，可展开。

- 自定义无边框窗口需要补齐最大化和边缘缩放，窗口按钮提供可达名称。



### 7.2 管理窗口与表单



- 管理窗口使用嵌套 `SplitPane`；宽度低于 1040px 时详情改为按需侧栏。

- 表单采用 `BorderPane`：中央为带 `ScrollPane` 的 `TabPane`，底部操作固定。

- 保存时校验所有页签，在页签显示错误数量并聚焦首个错误。

- 多行钩子编辑器内 Enter 必须换行，不触发保存。



### 7.3 表格与长文本



- 选择、名称、状态和操作列固定宽度，路径列占用剩余空间。

- 单元格使用 `OverrunStyle.CENTER_ELLIPSIS`，完整路径放入 `Tooltip`。

- 地址、提交号、路径和日志使用等宽字体。

- 日志使用虚拟化列表；大差异文件避免逐行节点和二次方 LCS 矩阵。

- 英文按中文约 1.35 倍预留，所有新增文案同时加入中英文资源。



### 7.4 键盘



- Tab 顺序与视觉阅读顺序一致，焦点始终可见。

- Enter 执行当前主操作；Esc 取消顶层编辑或弹窗。

- Delete 只打开删除确认，不直接删除。

- F5 / Cmd+R 刷新；搜索框提供清晰焦点和清除操作。

- 弹窗打开后聚焦合理字段，关闭后焦点返回原操作或原表格行。



## 8. 图标和资源



- Figma 已有 22 个 16px 网格、1.4px 描边线性图标，图标画板节点为 `4:2`。

- 无需新增插画或营销图片。

- 优先将简单图标路径转换为 JavaFX `SVGPath`，以便用 CSS 着色；也可导出 1×/2× PNG 作为回退。

- 不依赖 `ImageView` 直接渲染 SVG。

- 保留现有 `icons/app_icon.png` 应用图标。

- 若要求跨平台技术数据宽度一致，可随应用打包 `JetBrains Mono`；否则使用系统等宽字体回退。



## 9. 分批实施



### 阶段 1：P0 行为正确性



任务：



1. 将仓库保存/更新/导入与 `switchTo` 分离，删除当前仓库后正确清理并通知主窗口。

2. 在 DAO 层使用同一连接和事务保存服务器与钩子，异常向 UI 传播。

3. 建立 `DeploymentPlan`、逐服务器结果和失败目标重试模型。

4. 建立回滚影响模型，明确 `is_new` 文件删除语义和逐文件结果。

5. 先补行为测试，再接入新的视觉状态。



验收：



- 保存、编辑和导入仓库不改变当前工作区。

- 钩子失败不会关闭表单或显示整体成功。

- 部分失败只重试失败服务器，回滚只重试失败文件。



### 阶段 2：主题与共享组件



任务：



1. 引入全局 CSS、`EasyTheme` 和尺寸常量。

2. 落地按钮、输入框、复选框、页签、标签、Toast、进度和确认弹窗。

3. 迁移 `EasyTableStyles`，恢复统一焦点环。

4. 接入图标、字体回退、长路径省略和 Tooltip。

5. 为全部新文案补中英文资源。



验收：



- 主窗口和弹窗使用同一套颜色、尺寸和状态样式。

- 禁用、加载、错误、焦点不再只依赖透明度或颜色。



### 阶段 3：响应式与主窗口部署流



任务：



1. 使用 `SplitPane` 和 `BorderPane` 重构主窗口，补齐最大化和边缘缩放。

2. 持续展示部署摘要，点击发布后使用快照打开最终确认。

3. 接入部署中、成功、部分失败和失败画面。

4. 将日志改造成结构化、可过滤、可复制的虚拟化列表。

5. 保持刷新后各环境服务器选择，移除已不存在目标并提示。



验收：



- 1280×720 和 1500×1000 下完整完成选文件、选服务器、确认和查看结果。

- 修改文件或目标后，旧部署确认不能继续执行。



### 阶段 4：服务器与仓库管理



任务：



1. 落地服务器三栏管理和窄窗口详情侧栏。

2. 完成全量表单校验、五类连接测试状态、取消测试和原子保存。

3. 落地仓库管理及新增/编辑表单，保持显式工作区切换。

4. 统一凭证“已保存，不修改则保留”和隐藏字段保留行为。

5. 为无仓库、无环境、无服务器、搜索无结果、加载中和加载失败提供下一步。



验收：



- 浏览环境或仓库不会改变部署上下文。

- 通道往返切换不清空隐藏字段，过期测试结果不会覆盖新输入。



### 阶段 5：备份、回滚与安全操作



任务：



1. 落地备份筛选、影响文件选择、当前远程与备份差异。

2. 完成回滚确认、逐文件进度、结果和失败重试。

3. 完成导入预览、逐条进度、导出提醒和结果明细。

4. 完成首次指纹确认、指纹变更错误和未保存退出。

5. 危险确认统一对象名称、影响范围、取消默认焦点和防重复提交。



验收：



- 覆盖与删除分别确认，指纹变更没有普通绕过入口。

- 写入中的操作真实呈现进度，失败后可访问详情并恢复。



### 阶段 6：完整验证



执行：



```bash

mvn -pl easy-deploy-app -am test

mvn -pl easy-deploy-app -am -DskipTests install

mvn spring-boot:run -pl easy-deploy-app

```



重点更新现有：



- `EasyHostSettingMenuTest`

- `EasyServerHostPanTest`

- `UiMessagesTest`



补充测试：



- 仓库保存和导入不切换当前仓库。

- 主机与钩子事务失败回滚。

- 部署计划失效和逐服务器结果聚合。

- 回滚零选择、覆盖/删除影响和失败文件重试。

- 连接测试代数、取消和过期回调。

- 中英文资源完整性和长文本布局。



## 10. 端到端验收清单



- [ ] 保存、编辑和导入仓库均不改变当前工作区，只有显式动作才切换。

- [ ] 钩子保存失败不会关闭表单或显示整体成功。

- [ ] 修改文件或目标后，旧部署确认快照不能继续执行。

- [ ] 部署成功、部分失败和失败按服务器展示，重试范围准确。

- [ ] 回滚零选择不可用，覆盖与删除分别确认，结果逐文件呈现。

- [ ] 测试连接覆盖未测试、测试中、成功、失败和配置已修改。

- [ ] 测试取消和过期回调不会覆盖新输入。

- [ ] 保存、删除、导入、部署和回滚都有真实进行中状态及结果反馈。

- [ ] 浏览环境与“用于部署”环境相互独立。

- [ ] SFTP、跳板机和 Agent 往返切换保留隐藏字段。

- [ ] 1280×720 与 1500×1000 下所有主要操作可见。

- [ ] 中英文、长名称、长路径和长日志不遮挡主要操作。

- [ ] 纯键盘可完成选择、编辑、测试、保存和取消，焦点始终可见。

- [ ] 无仓库、无环境、无服务器、搜索无结果、加载中和加载失败均有明确下一步。

- [ ] 删除、未保存退出和指纹确认均以安全操作为默认选择。

- [ ] 指纹变更没有普通“仍然继续”入口。



## 11. 提交与审查建议



按阶段拆分为可独立审查的提交：



1. `fix: preserve repository and host configuration semantics`

2. `feat: add JavaFX design tokens and shared states`

3. `feat: redesign deployment workspace`

4. `feat: redesign server and repository management`

5. `feat: redesign backup rollback and security dialogs`

6. `test: cover responsive bilingual and keyboard workflows`



每次提交前检查：



- 不提交本地 `setting.db`、密钥、known_hosts、日志、缓存或真实服务器配置。

- 不夹带与本阶段无关的格式化或重构。

- 运行对应测试，并记录实际验证过的分辨率、语言和任务流。