# 本 Fork 的改动说明（upstream sync 指南）

上游：`MetaCubeX/ClashMetaForAndroid`　本 Fork：`PekingJam/ClashMetaForAndroid`

目标：**上游更新时能一条命令 rebase 过来**，所以定制代码尽量集中在独立文件里，
必须改上游文件的地方只留“一行挂点”，并统一带 `// FORK` 注释（XML 里用 `<!-- FORK -->`）。

## 分支约定

- `main`：本 Fork 的工作分支（默认分支），承载 `v2.11.38 + 定制提交`。
- `upstream/main`：上游镜像，只 fetch，不提交。
- 同步流程：

```bash
cd ~/projects/ClashMetaForAndroid
git fetch upstream
git rebase upstream/main          # 冲突通常只出现在下面「上游文件挂点」清单里
./gradlew :app:assembleMetaDebug  # 或 build-release.sh
git push --force-with-lease origin main
```

## 定制功能（全部以 FORK 注释标记）

1. **访问控制 · 智能选择大陆应用**
   - 新增 `app/.../scanner/ChinaAppScanner.java`（包名 → 组件类名 → dex 类名三级取证，
     结果按 `包名|versionCode` 缓存，4 线程并行）
   - `design/.../component/AccessControlMenu.kt`：菜单项 `select_china`
   - `design/.../AccessControlDesign.kt`：`Request.SelectChina`
   - `app/.../AccessControlActivity.kt`：`selectChinaApps()`（只追加、不清空，toast 报实际新增数）
   - `design/res/menu/menu_access_control.xml` + `values/strings.xml` + `values-zh/strings.xml`

2. **代理页：组卡片两列 + 组内节点纵向**
   - 新增 `design/.../fork/ProxyGroupCardAdapter.kt`（上游 `ProxyGroupAdapter` 不动）
   - 新增布局 `design/res/layout/fork_design_proxy.xml`（替代上游 `design_proxy.xml` 的
     ViewPager2 + TabLayout 横排）
   - `design/.../ProxyDesign.kt` 整体替换：使用 `ForkDesignProxyBinding` + GridLayoutManager
   - `design/.../ProxyViewConfig.kt`：`focusRingColor`
   - `design/.../ProxyView.kt`：TV 焦点边框
   - `design/.../model/ProxyState.kt`：`icon` / `type` 字段
   - `app/.../ProxyActivity.kt`：把 `group.icon` / `group.type` 写进 `ProxyState`

3. **代理组图标**
   - mihomo 的 `proxy-groups[].icon` 本来就在 Go 侧 JSON 里，只是原生桥没透出：
     - `core/.../native/tunnel/proxies.go`：`ProxyGroup.Icon`（2 行）
     - `core/.../model/ProxyGroup.kt`：`icon` 字段 + Parcel 读写（向后兼容默认 `""`）
   - `design/.../fork/GroupIconLoader.kt`：HttpURLConnection + LruCache + 磁盘缓存，
     不引入 Coil/Glide（避免 R8 瘦身风险）；SVG 回落到内置图标
   - `design/.../fork/ForkUi.kt`：按组名关键字匹配内置图标

4. **Android TV**
   - `app/.../TvMainActivity.kt` + manifest 的 `TvMainActivityAlias`（`LEANBACK_LAUNCHER`）
   - `design/.../fork/ForkTvMainDesign.kt` + `design/res/layout/fork_tv_design_main.xml`
     （左侧导航栏 + 右侧大卡片）
   - `MainDesign.kt`：`open` + 方法 `open`（供 TV 设计层覆写），`MainActivity.createDesign()`
   - 代理页在 TV 上自动变 3 列（`ForkUi.groupColumns`），节点有焦点描边

## 上游文件挂点清单（rebase 时重点看这里）

| 文件 | 改动 |
| --- | --- |
| `design/.../MainDesign.kt` | `open class` + 5 个 `open suspend fun` |
| `app/.../MainActivity.kt` | `open class` + `createDesign()` |
| `app/.../ProxyActivity.kt` | 2 行：`state.icon/type` |
| `design/.../ProxyDesign.kt` | 整文件替换（改动最大） |
| `design/.../ProxyView.kt` / `ProxyViewConfig.kt` | 焦点描边 / 颜色 |
| `design/.../AccessControlDesign.kt` / `AccessControlMenu.kt` | 枚举 + 菜单分支 |
| `app/.../AccessControlActivity.kt` | `selectChinaApps()` 调用与实现 |
| `design/.../model/ProxyState.kt` | 2 个带默认值的字段 |
| `core/.../model/ProxyGroup.kt` | `icon` 字段 + Parcel |
| `core/.../native/tunnel/proxies.go` | `Icon` 字段（2 行） |
| `design/res/menu/menu_access_control.xml` | 1 个菜单项 |
| `design/res/values*/strings.xml` | 5 条字符串 |

其余全部是新增文件：`design/.../fork/*`、`fork_*.xml`、`app/.../scanner/*`、
`app/.../TvMainActivity.kt`、`ic_fork_*` drawable、`fork_colors.xml`、`color/fork_card_stroke.xml`。

## 版本号

每次出包改 `build.gradle.kts`：`versionName = "2.11.38-forkN"`、`versionCode = 211038 + N`。

## 应用包名

本 Fork 的安装包名改成 `su.dae.meta`（`build.gradle.kts` 的默认 applicationId 为 `su.dae`，
meta flavor 自带 `.meta` 后缀）。manifest 里的 START/STOP/TOGGLE 广播 action 已改用
`${applicationId}.action.*` 占位符，改名后不会再和旧包名对不上。
