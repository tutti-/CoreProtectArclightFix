# CoreProtectArclightFix 1.0.0

Arclight 1.21.1 が BlockPlaceEvent の replacedBlockState に「置いたブロック自身」を
渡してしまうバグの補正プラグイン。CoreProtect が設置を「壊した→置いた」と
記録してロールバックが効かなくなる問題を防ぐ。

- 右クリック時に設置先候補の設置前状態を記録し、BlockPlaceEvent (LOWEST) で
  バグの署名 (置き換え前 == 置いたブロック) のときだけ replacedBlockState を
  リフレクションで正しい値に差し替える。BlockMultiPlaceEvent も同様。
- イベントはキャンセルしない。補正失敗時はログを1回出して補正を無効化する。
- 設定・コマンドなし。依存なし (CoreProtect は softdepend)。

## ビルド (ビルドボックス)

javac -cp paper-api.jar:adventure jars -d classes src/.../*.java
plugin.yml を classes/ にコピーして jar 化。

## 検証済み

- コンパイル成功 (Java 21, Paper API)
- リフレクション単体確認: replacedBlockState / states フィールドの差し替え可
- Arclight テスト環境 (/work/arclight-test) で起動・有効化・停止にエラーなし

- 実機 (Arclight 1.21.1 + CoreProtect) で設置ログが正常になることを確認済み

## English

A small Bukkit plugin that works around an Arclight 1.21.1 bug where
`BlockPlaceEvent`'s `replacedBlockState` contains the placed block itself
instead of the block that was replaced (usually air). Because of this,
CoreProtect logs every placement as "broke X, then placed X", which breaks
rollbacks. See Arclight issues #1970 and #1208.

- On right-click, the plugin records the pre-placement state of the likely
  target block. In `BlockPlaceEvent` (LOWEST priority, before CoreProtect's
  MONITOR handler) it replaces `replacedBlockState` via reflection only when
  it matches the bug signature (replaced state == placed block), restoring the
  recorded state (or air). `BlockMultiPlaceEvent` is handled the same way.
- Events are never cancelled. If the correction fails, the plugin logs once
  and disables itself.
- No config, no commands, no dependencies (CoreProtect is a softdepend).

### Install

Drop the jar into your Arclight server's `plugins` folder and restart.

### Verified

- Compiles with Java 21 against the Paper API
- Reflection replacement of `replacedBlockState` / `states` confirmed
- Boots cleanly on Arclight 1.21.1
- Confirmed in game with CoreProtect: placements are logged correctly again
