# Vuốt phím "." để mở bảng "! . , ?" (kiểu SwiftKey)

Ghi chép kỹ thuật cho tính năng vuốt phím "." trên GboardSamsung 18.5.4 (`18.5.4.993608717`).
Tính năng nhìn đơn giản nhưng phải đi sâu vào bộ xử lý chạm của Gboard; tài liệu này lưu lại
cách Gboard chạy, các lần sửa hỏng và vì sao, để lần sau (hoặc khi Gboard lên bản mới) không phải
dò lại từ đầu.

> Tên lớp như `qin`, `qil`, `qsl`, `qae`… là tên đã bị làm rối của **đúng bản 18.5.4** này.
> Bản Gboard khác sẽ đổi tên; dùng các chuỗi cố định (mục 6) để tìm lại.

## 1. Hành vi

- Chạm phím "." rồi nhích ngón lên, sang trái hoặc sang phải (~21 px) là bảng nhấn giữ
  **"! . , ?"** hiện ngay, không phải chờ nhấn giữ.
- Ngón tay đi tới đâu thì chọn ký tự đó (giống hệt sau khi nhấn giữ); nhả tay là gõ.
- Nhấn giữ rồi thả ngay: ra "," (ô chọn sẵn, từ 4.22.0+13; trước đó là ".").
- Chạm thường vẫn ra ".". Gõ lướt (glide typing) không còn bắt đầu từ phím ".".
- Nếu vì lý do gì không mở được bảng, cú vuốt vẫn gõ "?".

## 2. File liên quan

| Phần | Vị trí |
|---|---|
| Logic chính | `extensions/extension/src/main/java/dev/jason/gboardpatches/extension/addsymbols/GboardPeriodSwipeRuntime.java` |
| Gọi vào lúc Gboard nạp định nghĩa phím | `GboardAddSymbolsSoftKeyRuntime.patchSoftKeyMetadata` (hook có sẵn ở `SoftKeyView.s`, xem `RuntimeAbi.ADD_SYMBOLS_SOFT_KEY_RUNTIME_PATCH_SOFT_KEY_METADATA`) |
| 3 điểm móc mới vào Gboard | **Chưa có trong repo**: mới sửa thẳng trên smali ở thư mục build. Nguyên văn ở mục 5 |

## 3. Gboard xử lý phím và chạm thế nào

### 3.1 Định nghĩa phím

- `SoftKeyDef` (`com.google.android.libraries.inputmethod.metadata`): định nghĩa một phím.
  Trường `e` = Compose (độ nhạy vuốt, popupTiming…), `h` = danh sách ActionDef.
  `g(qae)` lấy hành động theo loại, `l(qae)` hỏi có hay không, `j()` = độ nhạy vuốt (`qcy`).
- `ActionDef`: một hành động của phím. `e` = loại (`qae`), `f` = danh sách `qbc` (dữ liệu
  phím), `p` = nhãn popup, `q` = icon popup, `g` = actionOnDown. `d()` = có popup hay không
  (nhãn hoặc icon đầu tiên khác rỗng). `b()` = `qbc` đầu tiên.
- `qbc`: dữ liệu phím. `c` = keycode, `d` = intention (`qbb`), `e` = data.
  Phím ".": keycode 56 (PERIOD), intention COMMIT, data ".". Mục "?" trong bảng nhấn giữ:
  keycode -10009 (PLAIN_TEXT), intention DECODE, data "?".
- `qae` (loại hành động): `a` PRESS, `b` LONG_PRESS, `c` SLIDE_UP, `d` SLIDE_DOWN,
  `e` SLIDE_LEFT, `f` SLIDE_RIGHT, `g` DOUBLE_TAP, `h` DOWN, …
- Bộ dựng: `qaf` cho ActionDef (`i(ActionDef)` sao chép, `a` loại, `n(qbc[])` dữ liệu,
  `t(String[])` nhãn popup, `d` icon, `c()` dựng); `qcv` cho SoftKeyDef (`k(SoftKeyDef)`
  sao chép, `t(ActionDef)` thêm/thay hành động, `l` độ nhạy vuốt, `b()` dựng).
- `qcy` (độ nhạy vuốt) và ngưỡng đo trên S25 (`qil.e..i`, tính trong `qil.o()`):
  ABSOLUTE 4 px, HIGH 21 px, NORMAL 42 px, LESS 84 px, NO_SLIDE 840 px.
- Phím "." của bàn phím S25 là view `A08` (`0x7f0b0008`), lấy từ một `<merge>` riêng nên
  **sửa XML layout không ăn**; phải sửa `SoftKeyDef` lúc chạy.

### 3.2 Theo dõi ngón tay

- `qil` (TouchActionBundle): nhận MotionEvent của bàn phím.
  - `h(MotionEvent)`: di chuyển (chuỗi "TouchActionBundle.handleActionMove").
  - `static t(qin, MotionEvent, int)`: nhấc tay ("TouchActionBundle.handleActionUp").
  - `m()`: hủy mọi ngón (gọi `qin.r(JI)`).
- `qin`: một ngón tay. Trường: `m` SoftKeyView đang chạm, `n` ActionDef hiện tại, `q` popup
  (`qsl`), `b/c` tọa độ bắt đầu, `A` hẹn giờ nhấn giữ, `L` Runnable nhấn giữ
  (`pvx` case 0xa: lấy LONG_PRESS, gọi `n(...)`, rồi `D(0)` mở bảng).
  - `h(FF qae)`: tính hướng vuốt theo ngưỡng của độ nhạy.
  - `j(qae)`: ActionDef theo loại.
  - `n(ActionDef, ZZZJI)`: chuyển sang hành động mới khi ngón di chuyển; nếu hành động có popup
    thì gọi `D(J)` ("TouchActionBundle.showPopup") mở popup rồi `u(...)`.
  - `u(...)`: quyết định có bắn hành động không. `q(...)`: bắn (gõ).
  - `G(MotionEvent, SoftKeyDef, II)`: khi nhấc tay mà popup đang mở, lấy mục popup đang chọn
    (`qsl.f`) để gõ; trả true thì `qil.t` bỏ qua đường bình thường.
  - `t(MotionEvent, I)` / `F(...)` ("TouchActionBundle.updateTargetView"): đổi sang phím khác
    khi ngón trượt ra khỏi phím.
  - `r(JI)`: reset/hủy.
- `qsl`: popup. `b()` đang hiện, `c(x, y, up)` chọn mục theo vị trí, kết quả ở `f`.
  View thật là `MaterialRectangularPopupView` → `qso.k(FF)`: ngón ra khỏi vùng popup thì bỏ chọn
  (trả null).

### 3.3 Gõ lướt (glide typing)

- `LatinGestureMotionEventHandler` (tên không bị làm rối) kế thừa
  `AbstractGestureMotionEventHandler`. Hàm `p(SoftKeyView)` quyết định một nét lướt có được bắt
  đầu từ phím này không: false nếu phím có hành động DOWN, là DEL, hoặc actionOnDown.
- Phím "." mặc định **được** bắt đầu nét lướt. Khi ngón đi đủ xa, bộ gõ lướt giành luôn cả chuỗi
  chạm và hủy các `qin` (`BasicMotionEventHandler.l()` → `qil.m()` → `qin.r()`), nên phím "."
  không bao giờ thấy lúc nhấc tay.

## 4. Các lần sửa hỏng và nguyên nhân (theo thứ tự)

1. **Sửa XML layout** thêm SLIDE_UP: không ăn vì phím "." của S25 lấy từ merge khác (A08).
   → Đổi sang sửa `SoftKeyDef` lúc chạy trong `patchSoftKeyMetadata`.
2. **Đã có SLIDE_UP mà không gõ gì.** Hành động vuốt có nhãn popup "?" nên `n()` → `D()` mở
   popup một ô "?". Khi nhấc tay, `G()` hỏi popup; ngón đã lệch khỏi ô nên `qsl.f = null` và
   Gboard coi như không chọn. → `pickSlidePopup` (móc trong `G`): popup của cú vuốt mà chưa
   chọn gì thì chọn "?".
3. **Vẫn không ăn**, video cho thấy vệt xanh: gõ lướt giành mất cú vuốt, đoán ra chữ ("Mở",
   "Có"…), `qin` bị `r()` trước khi nhấc tay. → `blocksGesture` (móc trong
   `LatinGestureMotionEventHandler.p`): phím "." đã vá thì không cho bắt đầu nét lướt.
4. Gõ được "?" nhưng vuốt trái/giữa/phải đều ra "?", trong khi SwiftKey mở bảng như nhấn giữ.
   → `openPopupForSlide` (móc ở đầu `qin.n`): khi Gboard chuyển sang một hành động vuốt của
   phím ".", chạy luôn Runnable nhấn giữ `qin.L` (và hủy hẹn giờ `qin.A` để bảng không mở lần
   hai), rồi bỏ qua phần còn lại của `n`. Từ đó Gboard tự lo việc chọn theo vị trí ngón.
   Độ nhạy vuốt của phím "." đặt HIGH (21 px) để bảng hiện gần như ngay khi ngón nhích.

Bài học khi dò: log dò lỗi từng giới hạn 200 dòng và đầy trước khi người dùng thử, làm mất đúng
những lần cần xem. Log chẩn đoán nên chỉ ghi khi trạng thái đổi, đừng cắt cứng theo số dòng.

## 5. Các điểm móc smali

Ba móc này nay do patch Kotlin
`patches/src/main/kotlin/dev/jason/gboardpatches/patches/gboard/features/addsymbols/GboardPeriodSwipeTouchPatch.kt`
chèn khi vá (đi kèm patch Custom Symbols; lệnh gọi khai báo trong `RuntimeAbi.kt`:
`PERIOD_SWIPE_OPEN_POPUP_FOR_SLIDE`, `PERIOD_SWIPE_PICK_SLIDE_POPUP`, `PERIOD_SWIPE_BLOCKS_GESTURE`).
Patch tìm hàm theo tên lớp/chữ ký của Gboard 18.5.4; riêng móc `qin.G` tìm lệnh đọc `qsl.f` đầu tiên
và chèn ngay trước nó. Mỗi móc chỉ chèn nếu hàm chưa có lệnh gọi đó, nên vá lại APK đã vá không
bị chèn đôi. Đoạn smali dưới đây là bản sửa tay ban đầu, giữ lại để đối chiếu.

Cả ba chèn ở **đầu** hàm, ngay sau `.locals`. Dùng `invoke-static/range` khi thanh ghi tham số
có thể vượt v15 (`invoke-static {…}` thường chỉ nhận v0–v15).

`qin.n` (`smali_classes5/qin.smali`):

```smali
.method public final n(Lcom/google/android/libraries/inputmethod/metadata/ActionDef;ZZZJI)V
    .locals 17
    invoke-static/range {p0 .. p1}, Ldev/jason/gboardpatches/extension/addsymbols/GboardPeriodSwipeRuntime;->openPopupForSlide(Ljava/lang/Object;Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :jd_slide_go
    return-void
    :jd_slide_go
    ...
```

`qin.G`: chèn **sau** đoạn `qsl.c(d, e, true)` (nhãn `:cond_0`), trước khi đọc `qsl.f`:

```smali
    :cond_0
    iget-object v0, p0, Lqin;->q:Lqsl;
    invoke-static {p0, v0}, Ldev/jason/gboardpatches/extension/addsymbols/GboardPeriodSwipeRuntime;->pickSlidePopup(Ljava/lang/Object;Ljava/lang/Object;)V
    iget-object v3, v0, Lqsl;->f:Lqbc;
```

`LatinGestureMotionEventHandler.p`
(`smali/com/google/android/apps/inputmethod/libs/latin5/handler/`):

```smali
.method protected p(Lcom/google/android/libraries/inputmethod/widgets/SoftKeyView;)Z
    .locals 4
    invoke-static {p1}, Ldev/jason/gboardpatches/extension/addsymbols/GboardPeriodSwipeRuntime;->blocksGesture(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :jd_gesture_ok
    const/4 v0, 0x0
    return v0
    :jd_gesture_ok
    ...
```

Hai móc đầu nằm trong classes5.dex. Móc thứ ba nằm trong classes.dex, nên khi build bằng apktool
phải dựng lại cả classes.dex.

## 6. Khi Gboard lên bản mới / khi chuyển thành patch Kotlin

Tìm lại các lớp bằng chuỗi cố định thay vì tên:

- Lớp ngón tay (`qin`): chứa `"TouchActionBundle.showPopup"` (hàm `D`) và
  `"TouchActionBundle.updateTargetView"` (hàm `F`).
  - `n`: hàm `public final`, chữ ký `(ActionDef, boolean, boolean, boolean, long, int)V`.
  - `G`: chữ ký `(MotionEvent, SoftKeyDef, int, int)Z`, đọc `qsl.f`.
  - `L`/`A`: Runnable/hẹn giờ được dùng trong hàm lên lịch nhấn giữ (`y()`: kiểm tra
    `SoftKeyDef.l(LONG_PRESS)` rồi `xqt.a(L, delay, MILLISECONDS)` gán vào `A`).
- Lớp TouchActionBundle (`qil`): `"TouchActionBundle.handleActionMove"`,
  `"TouchActionBundle.handleActionUp"`.
- `LatinGestureMotionEventHandler.p(SoftKeyView)Z`: tên lớp còn nguyên.

Trong Java, các tên trường Gboard được dùng qua reflection (`n`, `f`, `A`, `L`, `e`…) ở
`GboardPeriodSwipeRuntime`; bản Gboard mới phải đối chiếu lại toàn bộ.

### Sửa XML bàn phím mà máy vẫn hiện bản cũ

Gboard lưu bàn phím đã đọc từ XML vào `cache/auto_clean/kb_def…` và chỉ bỏ khi `versionCode` (hoặc
hệ điều hành) đổi. Bản vá giữ nguyên `versionCode`, nên cài đè xong vẫn dùng định nghĩa cũ. Vì vậy
thứ tự "! . , ?" vừa nằm trong XML (`long_press_data=", ? . !"`), vừa được
`GboardPeriodSwipeRuntime.commaFirst` đổi lúc chạy nếu gặp danh sách cũ `. ? , !`.

## 7. Cách dò lỗi đã dùng

- Log: `/sdcard/Android/data/<package>/files/voice-punct.log`, ghi qua
  `GboardVoicePunctuationRuntime.log(String)`. Đọc bằng
  `adb shell cat /sdcard/Android/data/<package>/files/voice-punct.log`.
- Dò luồng chạm: chèn tạm `invoke-static/range {p0 .. p1}, …->traceX(Object, Object)V` ở đầu
  `qin.q` (bắn), `qin.G`, `qin.B` (đổi phím), `qin.r` (hủy), `qil.t` (nhấc tay),
  `BasicMotionEventHandler.g` (mọi MotionEvent), và ở đầu `qin.h` để in dx/dy và hướng Gboard
  tính ra. Chỉ ghi trong vài giây sau khi chạm phím ".". Gỡ hết khi xong (đã gỡ ở commit 301a1f7).
- Video màn hình người dùng quay: tách khung bằng
  `ffmpeg -i video.mp4 -vf "fps=2,scale=270:-1,tile=7x2" sheet_%02d.png` để xem nhanh. Vệt xanh của
  gõ lướt chỉ thấy được qua video.
- Sau khi build, kiểm tra móc đã vào dex: `grep -a -o openPopupForSlide classes5.dex | wc -l`.

## 8. Việc còn lại

- Patch Kotlin ở mục 5 mới được biên dịch và đối chiếu với smali của 18.5.4; chưa chạy thử
  toàn bộ quy trình vá vì không có APK Gboard gốc chưa vá trên máy build.
- Cân nhắc thêm tùy chọn bật/tắt và chỉnh ngưỡng vuốt trong cài đặt.
