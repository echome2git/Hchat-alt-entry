# 聊天分组

在微信首页会话列表放两个标签：全部、私聊。

标签是列表头，有「Mac微信已登录」时排在这条横幅下面，没有时排在列表最上面。下滑时标签跟着列表走。

- 全部：不过滤
- 私聊：单聊。群聊、公众号和系统会话只留在「全部」

当前选项记在 `config.prop` 的 `mode`。私聊会换成一份只含私聊的列表，滑动时不再逐条过滤。插件设置里可以开关日志，默认关闭。

## 1.1.31 修复（2026-12-03）

- 适配微信 8.0.80 新版首页列表（`ConversationRecyclerView`，RecyclerView）：
  旧版只认 `ListView.addHeaderView`，在新列表上取不到插入点，`cgInstall` 直接放弃，
  表现为「标签不显示、全部/私聊都不生效」。
- 现在检测到 RecyclerView 宿主时，用一个纵向 `LinearLayout` 把「标签栏 + 原列表」包起来
  （`cgWrapWithHeader`），标签依然贴在列表上方、随列表一起滚动；
  卸载时 `cgUnwrapHost` 把列表还原回原位，不会残留容器。
- 列表过滤链路（`cgCaptureMvvmList` / `cgConvFill`）本来就是按 MvvmList 走的，
  包装后即可正常参与过滤，不再依赖 ListView 专用方法。
