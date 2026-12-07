# 接入 LX Music 音源对安装包体积的影响研判

> 调研日期：2026-12-06　基线版本：`9.9.9.9` / vc99999999（APK 5,676,802 字节）
> 结论口径：仅 `arm64-v8a` 单 ABI，release 混淆+资源裁剪开启，dex 与 so 均为 `Stored`（不压缩）

---

## 一、结论速览

**三个数字，取决于"接入"做到什么程度：**

| 方案 | 是否真正兼容 LX 音源脚本 | APK 增量 | 新体积 | 膨胀 |
|---|---|---:|---:|---:|
| **A. QuickJS 运行时**（LX 移动端官方同款） | ✅ 完整兼容 | **+1.29 ~ 1.48 MiB** | 6.70 ~ 6.89 MiB | **+24% ~ 27%** |
| **B. 系统 WebView + JS Bridge** | ✅ 完整兼容 | +0.08 ~ 0.20 MiB | 5.49 ~ 5.61 MiB | +1.5% ~ 3.7% |
| **C. 仅翻译上游 API，不做脚本运行时** | ❌ 只能接入固定几家 | ~0（−0.05 ~ +0.05 MiB） | ≈ 5.41 MiB | ≈ 0% |
| D. Rhino 纯 Java 引擎（备选） | ⚠️ 部分兼容（ES6 不全） | +1.3 ~ 1.6 MiB | 6.7 ~ 7.0 MiB | +24% ~ 30% |

**如果目标是"让用户导入现成的 LX 音源 `.js` 就能用"，必然要引入 JS 运行时，体积增量落在 A 或 B。**
**如果目标只是"多几个可用音源、不要求用户自定义"，C 方案几乎零膨胀。**

---

## 二、基线：当前 APK 的构成（实测）

对 `release/Megurine-9.9.9.9-arm64-v8a-release.apk` 逐 ZIP 条目统计：

| 类别 | 未压缩字节 | 占比 | 压缩方式 |
|---|---:|---:|---|
| `classes.dex` | 5,557,460 | **97.9%** | Stored（method=0） |
| `res/` | 77,472 | 1.4% | 混合 deflate |
| `OTHER`（resources.arsc + Manifest） | 32,332 | 0.6% | 混合 |
| `lib/` | 9,952 | 0.2% | Stored |
| `assets/` | 9,661 | 0.2% | Stored |
| 合计文件 | **5,686,877** | — | APK 本体 5,676,802 |

**关键含义**：本项目的 dex 和 so 都是 **Stored（不压缩）**，新增多少字节就 1:1 加多少到 APK 体积，没有 ZIP 压缩折扣可期待。因此 JS 引擎的 native 库是"硬增量"。同时，现有依赖已包含 OkHttp 3.14.9、`javax.crypto`（网易 weapi 的 AES/RSA 已在用）、`org.json`——**LX 音源脚本所需的网络与加密宿主能力，本项目已全部具备，不需要新增第三方库**。

---

## 三、技术前提：为什么"接入音源"必须引入 JS 运行时

LX Music 的设计是**壳与源分离**：

- 客户端本体**不内置任何音源逻辑**；音源是一段用户自行导入的 `.js` 脚本，通常托管在 GitHub/Gitee，单文件 8 KB ~ 几十 KB。
- 脚本在沙箱中运行，只拿到一个受控的 `globalThis.lx` 对象：

  ```js
  const { EVENT_NAMES, request, on, send, utils } = globalThis.lx
  // 声明能力
  send(EVENT_NAMES.inited, { sources: { wy: { actions: ['musicUrl'], qualitys: [...] } } })
  // 响应取链请求
  on(EVENT_NAMES.request, ({ source, action, info }) => Promise.resolve(url))
  ```

- 所有网络请求由宿主通过 `request(url, opts, cb)` 代发（绕过浏览器同源策略），`utils` 提供 `buffer / crypto / zlib`。
- 官方 LX Music Mobile（React Native）在移动端使用 **QuickJS** 作为音源沙箱引擎；桌面版 Electron 用隐藏 BrowserWindow。

**推论**：音源文件本身**不进 APK**（用户导入），体积压力全在 JS 引擎 + 宿主桥接层。这是最容易被误算的地方——有人以为"音源才 8.5 KB，接入只要几 KB"，实际差了两三个数量级。

---

## 四、方案 A：QuickJS 运行时（真实兼容，+1.29 ~ 1.48 MiB）

从阿里云镜像拉取 `io.github.taoweiji.quickjs:quickjs-android:1.4.0`，实测其内部构成：

| 组件 | 文件 | 实测字节 | 是否进 APK |
|---|---|---:|---|
| JS 引擎核心 | `jni/arm64-v8a/libquickjs.so` | 997,336 | ✅ |
| JNI 绑定层 | `jni/arm64-v8a/libquickjs-android.so` | 231,480 | ✅ |
| **SO 小计** | — | **1,228,816（1.17 MiB）** | ✅ |
| Java → DEX | `classes.jar` 30 个 class，经 d8 (`--min-api 33`) 实测 | 64,772 | ✅（R8 后略增或持平） |
| AAR 包体（参考） | 含 4 个 ABI | 2,094,722 | ❌ 其余 ABI 被 `abiFilters` 排除 |

**增量拆解：**

| 项 | 估算字节 | 性质 |
|---|---:|---|
| 两个 arm64 SO | 1,228,816 | **实测** |
| QuickJS binding dex | 64,772 | **实测**（d8 转换） |
| `lx` 协议注入层（`EVENT_NAMES` / `on` / `send` / `request` / `utils`） | 20 ~ 40 KB | 估算 |
| 音源管理（导入、存储、启停、能力声明、设置 UI） | 40 ~ 110 KB | 估算 |
| 可选：内置 2~3 个默认音源 `.js` 到 assets | 20 ~ 60 KB | 估算（可省） |
| **合计** | **1.29 ~ 1.48 MiB** | |

- 膨胀比例：**+24% ~ 27%**，APK 从 5.41 MiB 增至约 6.70 ~ 6.89 MiB。
- 若未来增加 `armeabi-v7a`，再叠加 584,944 字节（两个 so），总增量升至约 1.85 MiB。
- 优点：与 LX 音源生态 100% 协议兼容，用户可导入任意现成音源；引擎支持 ES2020。
- 代价：近 1.2 MiB 的 native 库是纯硬成本；需要 JNI 稳定性验证；Kotlin 严格警告配置下要处理 binding 层的返回值检查。

---

## 五、方案 B：系统 WebView + JS Bridge（真实兼容，+0.08 ~ 0.20 MiB）

把音源脚本注入一个隐藏 WebView（`addJavascriptInterface` 暴露 `window.lx`），用系统自带 V8 执行：

| 项 | 增量 | 性质 |
|---|---:|---|
| native SO | **0** | WebView 由系统提供，不计入 APK |
| JS Bridge + `lx` 协议层 | 30 ~ 60 KB dex | 估算 |
| 隐藏 WebView 生命周期/沙箱管理 | 30 ~ 80 KB dex | 估算 |
| 音源管理 UI + 存储 | 20 ~ 60 KB dex | 估算 |
| 内置空壳 HTML 宿主页 | 1 ~ 3 KB assets | 估算 |
| **合计** | **0.08 ~ 0.20 MiB** | |

- 膨胀仅 **+1.5% ~ 3.7%**，是体积最优的完整兼容方案。
- **工程障碍**（比体积更值得评估）：
  1. WebView 必须在有 Looper 的线程创建，且依赖 Activity 上下文；本项目取链由 `GdStreamDataSource` 在播放线程/后台协程发起，接入需要一套独立的 WebView 宿主线程或前台 Service。
  2. 进程/内存开销远高于 QuickJS——系统 WebView 首次初始化会加载完整 Chromium 渲染栈（几十 MB 常驻），对一个音乐播放器是显著负担。
  3. 需要严格关闭文件访问、导航、弹窗，限制脚本能力（参照 LX 桌面版 `contextIsolation: true` + 权限全拒），否则导入第三方脚本有安全风险。
  4. 音源脚本用 `utils.crypto`（AES/MD5/SHA）时需在 Java 侧实现并注入，这部分可用现有 `javax.crypto`，无额外依赖。

---

## 六、方案 C：只翻译上游 API（零膨胀，但非真正"接入"）

不走脚本运行时，直接在 `StreamApi.kt` 中新增几家 LX 音源背后的上游聚合 API 调用：

- 完全复用现有 `OkHttp`、`org.json`、`javax.crypto`，只增加 URL/参数/签名逻辑。
- 增量 **~0**，甚至可因删除网易 weapi 的 RSA 加密实现而**减少** dex。
- 代价：
  - 用户无法导入自己的音源 `.js`，失去 LX 最核心的"音源可插拔"能力；
  - 上游 API 一变就必须发版，回到本项目当前 GD 音源的老问题；
  - 聚合音源普遍有多链路回退、URL 缓存（6 小时 / 500 条）等调度逻辑，纯 Kotlin 重写工作量和后续维护不低。

---

## 七、方案 D：Rhino（不推荐）

纯 Java JS 引擎，无 native SO，但：
- dex 增量约 1.3 ~ 1.6 MiB（比 QuickJS SO 还大）；
- ES6/ES2020 支持不全，LX 音源普遍使用 `const`/箭头函数/`Promise`/可选链，兼容性风险高；
- 性能显著低于 QuickJS。

**排除。**

---

## 八、影响估算的变量与风险

1. **ABI 数量**：当前 `abiFilters` 仅 `arm64-v8a`，已是最小配置。加一个 ABI 就多约 0.56 MiB（QuickJS）。
2. **R8 裁剪效果**：QuickJS binding 的 30 个类在实际接入中基本都会用到（JSContext/JSObject/JSArray/JSFunction/模块加载/线程池），裁剪空间很小；64,772 字节可视为 dex 增量下限。
3. **`build.gradle.kts` 的 `allWarningsAsErrors = true`**：引入 Java binding 时要注意 Kotlin 调用侧的类型可空性与返回值检查，否则编译不过——但不影响体积。
4. **dex 增多可能触发 multidex**：当前 5.55 MiB 单 dex 未触 64K 方法数上限。新增约 100 KB dex 不会导致 dex 分包；即使分包，也只是多一个 `classes2.dex`，体积增量仍是 1:1。
5. **默认音源是否内置**：LX 官方从不内置音源。若内置以"开箱即用"，每个 `.js` 约 8.5 ~ 50 KB，2~3 个约 20~60 KB，可忽略但需确认合规。
6. **基线 APK 的 `baseline.prof`**：新增类会改变启动配置，但文件仅 8 KB 级，体积影响可忽略。

---

## 九、研判建议

1. **如果实验目标是验证"LX 音源能不能用"**：先在 `test` 分支用 **方案 B（WebView）** 做原型，体积代价最小、迭代最快；确认协议兼容性和音源可用率后，再决定是否切 QuickJS。
2. **如果要做成正式功能**：选 **方案 A（QuickJS）**。体积 +1.3 MiB（约 +25%）换来完整的生态兼容性与可控的沙箱，长期维护成本最低；这是 LX 官方移动端的选择，不是权宜之计。
3. **如果只想解决"歌源不够稳"**：选 **方案 C**，零膨胀，但要把预期从"接入 LX 音源"降级为"增加两三个上游接口"。
4. **无论如何**：音源 `.js` 不应内置进 APK。让用户自行导入既是 LX 的产品设计，也规避了版权与合规风险。

**一句话回答**：真正接入 LX 音源，安装包会从 5.41 MiB 增至约 **6.7 MiB（+25%）**；用系统 WebView 可压到 **5.5 MiB 左右（+2~4%）**；只换 API 则**几乎不膨胀**。
