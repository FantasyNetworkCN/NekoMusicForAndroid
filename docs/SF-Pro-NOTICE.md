# SF Pro 歌词字体说明

`app/src/main/res/font/sf_pro_lyric_*.otf` 是从 Apple 官方 SF Pro 字体包中提取并裁剪的
SF Pro Text 子集，用于播放页歌词中的拉丁字母、数字、希腊/西里尔字母和符号。

- 版权：Apple Inc.
- 来源：<https://devimages-cdn.apple.com/design/resources/download/SF-Pro.dmg>
- SF Pro 不包含中日韩字形，歌词中的中文、日文等字符固定回退到仓库内置的 Noto Sans SC
  （SIL Open Font License 1.1，许可文本见 `app/src/main/assets/licenses/NotoSansSC-OFL.txt`）。
- SF Pro 不适用本项目的 GPLv3 许可，仍受 Apple 字体许可约束；发布分发前请确认拥有相应分发权。
  Apple 字体许可文本见 `app/src/main/assets/licenses/SF-Pro-License.rtf`。
