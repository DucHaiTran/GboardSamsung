# Cài đặt mặc định lấy từ S25

Ảnh chụp cài đặt Gboard trên S25 ngày 2026-12-10, nhúng vào APK để máy mới cài lần đầu có sẵn cấu hình giống S25.

## Cách hoạt động

- `assets/np_seed/de/`: file cài đặt chính của Gboard (lưu ở vùng device-protected).
  Chỉ giữ các mục người dùng chọn: ngôn ngữ (vi, en-US), dịch, bảng nhớ tạm, thanh công cụ,
  ký hiệu nhấn giữ, phím emoji/ngôn ngữ. Bỏ hết mốc thời gian, bộ đếm và trạng thái nội bộ.
- `assets/np_seed/ce/`: cài đặt của bản vá (`gboard_patches_settings`, thứ tự chân trang ký hiệu,
  công cụ viết AI, ẩn danh).
- `java/np/Seed.java`: biên dịch thành `classes9.dex`. Khi app khởi động, nó chép các file trên vào
  `shared_prefs` **chỉ khi file chưa tồn tại**, rồi tạo file đánh dấu `np_seed_done_de`/`np_seed_done_ce`.
  Máy đã có cài đặt sẽ không bị ghi đè.
- Móc gọi: thêm dòng đầu tiên vào `Lneg;->attachBaseContext` (lớp cha của `HiltLatinApp`, trong `classes.dex`):

```smali
invoke-static {p1}, Lnp/Seed;->run(Landroid/content/Context;)V
```

`neg` là tên bị làm rối của bản 18.5.4; đổi phiên bản Gboard thì phải tìm lại.

## Cập nhật ảnh chụp

Cài tạm một bản có `android:debuggable="true"` lên S25 (giữ nguyên dữ liệu), rồi:

```sh
adb exec-out "run-as <pkg> tar -C /data/user_de/0/<pkg> -cf - shared_prefs" > de.tar
adb exec-out "run-as <pkg> tar -C /data/data/<pkg> -cf - shared_prefs" > ce.tar
```

Lọc lại các mục như trên, rồi cài lại bản thường (bản debuggable chạy chậm hơn).

Chưa có: chủ đề, chiều cao bàn phím, từ điển cá nhân (không nằm trong các file này).

## Con trỏ nhập chữ trong màn hình Bản vá Gboard

`java/np/Cursor.java` (cũng nằm trong `classes9.dex`): con trỏ vẽ bằng màu chữ hiện tại của ô nhập, nên luôn tương phản với nền theo theme.
Gọi `invoke-static {vX}, Lnp/Cursor;->fix(Landroid/widget/EditText;)V` ngay sau mỗi `new EditText(ctx)` trong `smali_classes6/dev/jason/…` (8 chỗ).

## Màu chữ nút trong hộp thoại Bản vá Gboard

`java/np/Dlg.java` (cũng nằm trong `classes9.dex`): tô các nút Đóng/Hủy/Lưu bằng màu chữ chính của theme hộp thoại (trắng trên nền tối, đen trên nền sáng), in đậm.
Trong APK đã vá, thân hàm `GboardPatchesSettingsActivity->tintDialogButtons(AlertDialog)` được thay bằng `invoke-static {p1}, Lnp/Dlg;->tint(Landroid/app/AlertDialog;)V`.
Mã nguồn extension cũng đã sửa theo cách tương tự (`tintDialogButtons` và hộp thoại xem trước bàn phím), nên khi build lại bằng Morphe thì không cần móc smali này nữa.
