# SF 图标字体

`sf_pro_vf.ttf` 与 `sf_pro_subset.ttf` 已按 `NekoSymbol.kt` 当前使用的码点裁剪。

新增 `NekoSymbol` 图标时，必须同步重新生成字体，否则新图标会降级为通用信息图标：

```bash
python3 -m fontTools.subset sf_pro_vf.ttf \
  --unicodes-file=used-codepoints.txt \
  --output-file=sf_pro_vf.ttf \
  --layout-features='' --no-layout-closure \
  --glyph-names --symbol-cmap --legacy-cmap \
  --notdef-glyph --notdef-outline --recommended-glyphs \
  --name-IDs='1,2,3,4,5,6' \
  --drop-tables+=DSIG,GSUB,GPOS,GDEF
```

`NekoSfSubsetOnlyCodePoints` 中的 4 个特殊码点单独写入 `sf_pro_subset.ttf`。
