# Đổi chỗ phím micro và nút menu (4 ô vuông)

Tùy chọn mới trong Cài đặt Gboard > Tùy chọn: **Đổi chỗ phím micro và nút menu** (khóa `pref_np_swap_header_keys`, mặc định tắt).

- `np_hk_*.xml`: bản sao các nút trên thanh công cụ với ràng buộc trái/phải đảo ngược. Id view giữ nguyên để Gboard gắn đúng phím.
- `np_hdr_*.xml`: bản sao 6 layout thanh công cụ (`053c 052f 0530 0542 052a 053e`) dùng các nút đã đảo.
- `swap-header.patch`: bọc 35 thẻ `<view type="header">` trong 31 file bàn phím bằng
  `<if pref_np_swap_header_keys="true">` (dùng layout đảo) / `<else>` (layout gốc), thêm công tắc vào
  `setting_preferences.xml` và thêm khóa vào `array_0x7f0300b1` (danh sách khóa làm Gboard nạp lại bàn phím).

## Đăng ký điều kiện `pref_np_swap_header_keys`

Gboard chỉ hiểu các điều kiện `<if pref_…>` có trong danh sách id chuỗi của `Lewp;` (`:array_1`, nạp vào `ImeListDef`).
Khóa lạ bị bỏ qua, nên cần:

- Thêm chuỗi `np_swap_header_pref` = `pref_np_swap_header_keys`, ghim id `0x7f1416ff` trong `public.xml`.
- Trong `smali/ewp.smali`: thêm `0x7f1416ff` vào `:array_1` và tăng `const/16 p0, 0xd` thành `0xe` (kích thước mảng).

Thanh nhập giọng nói và thanh dịch dùng cùng hai vị trí nút này nên đổi theo.
