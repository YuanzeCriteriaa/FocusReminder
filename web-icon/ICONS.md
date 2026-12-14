# 网页端图标资源（源自 Android v2.9.1 图标重设计）

来源：`app/src/main/res/drawable/ic_launcher_legacy.xml`（渐变底 + 对角双露玻璃层叠卡 + 蓝色进度环时钟），手工转 SVG 后渲染。

| 文件 | 用途 |
|---|---|
| `icon.svg` | 矢量源（满幅方底），站内 Logo / PWA 图标源，可无损缩放 |
| `icon-rounded.svg` | 圆角变体（复刻 Android legacy 圆角矩形），如需带圆角的展示图 |
| `icon-512.png` / `icon-192.png` | PWA manifest 图标（`icons` 512/192） |
| `icon-180.png` | apple-touch-icon |
| `icon-32.png` | favicon |

HTML 头参考：

```html
<link rel="icon" sizes="32x32" href="/icon-32.png">
<link rel="icon" href="/icon.svg" type="image/svg+xml">
<link rel="apple-touch-icon" href="/icon-180.png">
```

PWA manifest 的 `icons` 用 192/512 两档，`theme_color` 可取渐变主色 `#529BEE`。

注意：`icon.svg`/PNG 均为满幅方底（无内置圆角），浏览器标签页与系统会自行套圆角遮罩，这是预期行为；需要圆角外观时用 `icon-rounded.svg`。
