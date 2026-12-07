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
