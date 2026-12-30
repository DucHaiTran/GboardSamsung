# SwiftKey-style numpad (`numpad_swiftkey`)

Resources for the SwiftKey-style pages that `?123` opens. They were built and tested by editing
an apktool decode of the patched Gboard 18.5.4 (`18.5.4.993608717-release-arm64-v8a`).
They are not wired into a Kotlin resource patch yet.

Page 1 (`numpad_swiftkey`, opened by `?123`):

```
#   đ  &  _  -   1 2 3   ?
@   (  )  =  +   4 5 6   !
!?# '  :  %  /   7 8 9   ⌫
ABC "  ␣     *   , 0 .   ↵
```

Page 2 (`numpad_swiftkey_sym`, opened by `!?#`; long-press `!?#` opens Gboard's own symbols page):

```
$   €  ¥  ¢  ©  ®  ™  ~  ¿
⇥   [  ]  {  }  <  >  ^  ¡
123 `  ;  ÷  \  |  ¦  ¬  ⌫
ABC ␣        ×  §  ¶  °  ↵
```

## Files

| File | Goes to | What it is |
|---|---|---|
| `res/layout/np_swiftkey.xml` | `res/layout/` (new) | Page 1 key-cell layout |
| `res/layout/np_swiftkey_sym.xml` | `res/layout/` (new) | Page 2 key-cell layout |
| `res/xml/np_numpad_kb.xml` | `res/xml/` (new) | Page 1 keyboard definition (`LatinDigitsKeyboard`) |
| `res/xml/np_numpad_sym_kb.xml` | `res/xml/` (new) | Page 2 keyboard definition |
| `res/xml/np_softkeys.xml` | `res/xml/` (new) | Extra symbol keys, page switch keys, Tab |
| `res/values/ids.xml` | merge into `res/values/ids.xml` | New ids (`npv_*` cells, `npk_*` keys) |
| `res/values/public.xml` | merge into `res/values/public.xml` | Pins those ids to fixed numbers |
| `res/xml-stock/xml_0x7f170c0a.xml` | replaces `res/xml/xml_0x7f170c0a.xml` | Letter long-press symbols in SwiftKey order, for `vi` and `en-US` only |
| `res/xml-stock/xml_0x7f170c07.xml` | replaces `res/xml/xml_0x7f170c07.xml` | Maps the period key to `npk_period` for `vi` and `en-US` |
| `res/xml-stock/xml_0x7f170efd.xml` | replaces `res/xml/xml_0x7f170efd.xml` | Defines `npk_period` (popup `! . , ?`, `,` preselected, hint `,!?`) |
| `res/xml-stock/xml_0x7f170f00.xml` | replaces `res/xml/xml_0x7f170f00.xml` | Defines the Vietnamese tone keys `npk_vi_g/h/j/k/l` |
| `res/values-stock/styles-key-gap.patch` | `patch -p1` on the decode | Caps the key bottom inset at 6dip in every theme, so the keys look taller |
| `res/layout-stock/layout_0x7f0e050f.xml` | replaces `res/layout/layout_0x7f0e050f.xml` | Phone symbols-page bottom row without the `1234` key, so the space bar is centred |

## Registering the keyboard types

Insert the following lines immediately before **every**
`<keyboard def="@xml/xml_0x7f1707c4" type="digit" ...>` element:

```xml
<keyboard def="@xml/np_numpad_kb" type="numpad_swiftkey" />
<keyboard def="@xml/np_numpad_sym_kb" type="numpad_swiftkey_sym" />
```

In 18.5.4 that element appears in 17 files: `xml_0x7f1701ff`, `xml_0x7f170200`, `xml_0x7f170201`,
`xml_0x7f170205`, and `xml_0x7f170907` through `xml_0x7f170913`. Those names come from apktool
on the obfuscated resource table, so a patch should match the `type="digit"` keyboard entry,
not the file names.

## Long-press symbols

```
a @  s #  d &  f *  g -  h +  j =  k (  l )
z _  x ₫  c "  v '  b :  n ;  m /
```

Vietnamese only, tone mark first: `g` huyền/`-`, `h` hỏi/`+`, `j` ngã/`=`, `k` sắc/`(`, `l` nặng/`)`.
The tone items send the Telex letters `f r x s j` to the decoder. Not yet tested on a device.

The popup puts the first item of `long_press_data` at the highlighted cell and the rest alternately
to its right and left. `, ? . !` is therefore written in that order to display as `! . , ?`.

## Runtime side

`GboardNumpadRuntime.DIGIT_KEYBOARD = "numpad_swiftkey"` makes the `?123` press switch to page 1.
Ship that change only together with these resources. Without them the switch has no target.

## Notes

- Keep obfuscated references (`@style/style_0x7f15…`, `@id/id_0x7f0b…`, `@xml/xml_0x7f17…`)
  pinned to 18.5.4 and re-map them when you bump the Gboard version.
- Horizontal rows need key styles whose parent sets `layout_width=0dip`. Use `style_0x7f150722`
  for light keys and `style_0x7f1506e5` for dark keys. The stock dark numpad style `style_0x7f15070f`
  is meant for vertical columns (`fill_parent` × `0dip`) and blanks out the whole row.
- In `softkey_list` templates, `$` cannot be a `param_data` value, because it collides with the
  `$param_data$` placeholder. `npk_dollar` is therefore a full softkey using `U+0024`.
- Gboard keeps parsed keyboard definitions in its cache and in the running process. After you
  reinstall a build that changes these XMLs, clear the app cache (Settings > Apps > Storage) and
  restart the IME, or the old key layout stays on screen.
