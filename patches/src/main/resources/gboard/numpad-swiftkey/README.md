# SwiftKey-style numpad (`numpad_swiftkey`)

Resources for the 3x3 numpad that `?123` opens. They were built and tested by editing
an apktool decode of the patched Gboard 18.5.4 (`18.5.4.993608717-release-arm64-v8a`).
They are not wired into a Kotlin resource patch yet.

Layout:

```
#   đ  &  _  -   1 2 3   ?
@   (  )  =  +   4 5 6   !
!?# '  :  %  /   7 8 9   ⌫
ABC "  ␣     *   , 0 .   ↵
```

## Files

| File | Goes to | What it is |
|---|---|---|
| `res/layout/np_swiftkey.xml` | `res/layout/` (new) | Key-cell layout: 4 rows of `SoftKeyView` |
| `res/xml/np_keyboard.xml` | `res/xml/` (new) | Keyboard definition (`LatinDigitsKeyboard`). It reuses stock digit softkeys and maps keys to the cells |
| `res/xml/np_softkeys.xml` | `res/xml/` (new) | Extra symbol keys that the stock digit keyboard lacks (`# đ & _ @ ' : " ? !`) |
| `res/values/ids.xml` | merge into `res/values/ids.xml` | 44 new ids (`npv_*` cells, `npk_*` keys) |

## Registering the keyboard type

Insert the following line immediately before **every**
`<keyboard def="@xml/xml_0x7f1707c4" type="digit" ...>` element:

```xml
<keyboard def="@xml/np_keyboard" type="numpad_swiftkey" />
```

In 18.5.4 that element appears in 17 files: `xml_0x7f1701ff`, `xml_0x7f170200`, `xml_0x7f170201`,
`xml_0x7f170205`, and `xml_0x7f170907` through `xml_0x7f170913`. Those names come from apktool
on the obfuscated resource table, so a patch should match the `type="digit"` keyboard entry,
not the file names.

## Runtime side

`GboardNumpadRuntime.DIGIT_KEYBOARD = "numpad_swiftkey"` makes the `?123` press switch to this type.
Ship that change only together with these resources. Without them the switch has no target.

## Notes

- Keep obfuscated references (`@style/style_0x7f15…`, `@id/id_0x7f0b…`, `@xml/xml_0x7f17…`)
  pinned to 18.5.4 and re-map them when you bump the Gboard version.
- Horizontal rows need key styles whose parent sets `layout_width=0dip`. Use `style_0x7f150722`
  for light keys and `style_0x7f1506e5` for dark keys. The stock dark numpad style `style_0x7f15070f`
  is meant for vertical columns (`fill_parent` × `0dip`) and blanks out the whole row.
