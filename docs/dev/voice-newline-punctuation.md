# Ra lệnh dấu câu và "xuống dòng" bằng giọng nói

Ghi chép kỹ thuật cho phần "Nhập liệu bằng giọng nói nâng cao" trên GboardSamsung 18.5.4
(`18.5.4.993608717`): nói "chấm", "phẩy", "hai chấm", "xuống dòng", "xóa từ"… để gõ dấu hoặc
sửa chữ. Phần "xuống dòng" đã phải sửa nhiều lần vì Gboard coi ký tự xuống dòng như phím Enter.
Tài liệu này lưu lại cách Gboard xử lý giọng nói, các cách đã thử và hỏng, cách đang dùng, và
cách gỡ lỗi. Mục đích là lần sau không phải dò lại từ đầu.

> Tên lớp như `aaru`, `pdf`, `pcy`, `pdl`… là tên đã bị làm rối của **đúng bản 18.5.4** này.
> Bản Gboard khác sẽ đổi tên.

## 1. Hành vi

- Nói một cụm lệnh (ví dụ "chấm") rồi **ngừng một chút** (mặc định 0,75 giây, chỉnh trong cài
  đặt). Cụm đó đổi thành dấu. Nói liền không ngừng thì cụm vẫn là chữ. Vì vậy câu "tôi chấm điểm"
  không bị đổi nhầm.
- "Xuống dòng": dòng hiện tại được ghi hẳn vào ô nhập ngay sau khi ngừng nói, nhanh như các dấu
  khác. Phần nói tiếp bắt đầu ở dòng mới, viết hoa chữ đầu, không có dấu cách thừa ở đầu dòng.
  Mic **không tắt**.
- Dấu đã xác nhận (chấm, phẩy, hai chấm, chấm hỏi, xuống dòng…): toàn bộ chữ đứng trước dấu được
  ghi hẳn vào ô, hết gạch chân (mục 5).
- Nói dài mà không có dấu: khi phần đang soạn dài quá 40 ký tự thì phần đầu được ghi hẳn, chỉ để
  lại 4 từ cuối gạch chân vì bộ nhận dạng còn có thể sửa chúng.
- Bấm nút mic để tắt không còn làm mất chữ của câu dài (mục 7).
- "Xóa từ" / "xóa hai từ"…: xóa từ vừa nói trước nó. Nếu trước đó trong câu không còn từ nào thì
  xóa từ đã có sẵn trong ô nhập. Một dấu câu, hoặc một lần xuống dòng, cũng tính là một từ.
- Tự viết hoa đầu câu và đầu dòng. Chữ ở giữa câu giữ hoa/thường như Gboard hiện: Gboard hạ các
  chữ hoa mà bộ nhận dạng tự đặt giữa câu ("Nhưng" → "nhưng").

## 2. File liên quan

| Phần | Vị trí (trong `extensions/extension/src/main/java/dev/jason/gboardpatches/extension/advancedvoice/`) |
|---|---|
| Đổi chữ thành dấu, không phụ thuộc Android (có unit test) | `VoicePunctuationTransformer.java` |
| Danh sách cụm lệnh, loại dấu | `VoicePunctuationRules.java` |
| Móc vào Gboard: nhận kết quả, gửi lại, ghi hẳn (tới dấu, xuống dòng, chữ dài), sửa chữ Gboard ghi thiếu | `GboardVoicePunctuationRuntime.java` |
| Cài đặt (bật/tắt, thời gian chờ, danh sách cụm) | `GboardVoiceExtrasSettings.java` |
| Icon mic kiểu SwiftKey | `GboardVoiceMicIcon.java` |
| Unit test | `extensions/extension/src/test/java/.../advancedvoice/VoicePunctuationTransformerTest.java` |

Điểm móc (xem `RuntimeAbi`):

- Đầu hàm `LatinIme.j(aaru, sgm, String)` gọi `onVoiceResult(sink, result, options, extra)`.
  Mọi kiểu nhập giọng nói của Gboard đều đưa kết quả qua hàm này. Hàm móc trả về kết quả mà
  Gboard sẽ hiển thị, có thể đã sửa.
- Đầu hàm `LatinIme.fI()` (báo hết giọng nói khi tắt mic) gọi `onMicStopping()` (mục 7, "Câu bị
  lặp khi tắt mic").
- `onUpdateSelection` của bàn phím gọi `onUpdateSelection(...)` để biết con trỏ và vùng đang
  soạn.
- Đầu hàm `VoiceSolidPulsatingAnimationView.onDraw` gọi `GboardVoiceMicIcon.draw` (icon mic).
- Khi phiên nhập kết thúc (bàn phím ẩn đi, hoặc đổi sang bàn phím khác) thì gọi `onSessionEnded()`
  (qua `GboardSecondToolbarLifecycleRuntime.end`).

## 3. Gboard nhận kết quả giọng nói thế nào

- Bộ nhận dạng gửi liên tục các **giả thuyết** (hypothesis). Mỗi giả thuyết là **toàn bộ câu nói
  từ đầu tới giờ**, không phải phần mới thêm. Nó có thể sửa lại cả những từ đã gửi trước đó.
- Proto kết quả: `aaru`. Trường `b` là danh sách đoạn `aary`. Trong `aary`: `c` là chữ,
  `b` là bit "có trường", `d` là cờ "kết quả cuối" (final). `aaln` là lớp gốc của message:
  `o()` ra builder, `E(aamd)` chép danh sách. `aali` là builder: `t()` copyOnWrite, `b` là
  instance, `o()` build. Hàm nhận `sgn.j(aaru, sgm, String)` dùng để gửi lại một giả thuyết đã
  sửa (lớp `Proto` trong runtime).
- Gboard hiển thị giả thuyết dưới dạng **chữ đang soạn** (composing text, có gạch chân). Chỉ khi
  có kết quả cuối, hoặc khi mic tắt, Gboard mới ghi hẳn (commit) vào ô nhập.

## 4. Chờ ngừng nói rồi mới đổi dấu

1. Mỗi giả thuyết: `trailingKeys` tìm các cụm lệnh nằm **ở cuối** câu. Mỗi cụm có một khóa
   `vị trí:cụm:từ đứng trước`, ví dụ `11:xuống dòng:chấm` (vị trí là số thứ tự từ).
2. Nếu còn khóa chưa xác nhận thì hẹn `fire()` sau thời gian chờ. Giả thuyết mới đến sẽ huỷ hẹn
   cũ và hẹn lại.
3. `fire()` thêm các khóa vào `CONFIRMED`, đổi lại câu bằng `transform`, dựng lại proto
   (`Proto.rebuild`), rồi gửi cho Gboard (`Proto.dispatch`). Trong lúc gửi, cờ `applying` bật
   để hàm móc bỏ qua chính giả thuyết đó.
4. Các giả thuyết sau vẫn còn chữ "chấm", nhưng khóa của nó đã có trong `CONFIRMED` nên được đổi
   ngay.
5. Nếu Gboard đã ghi hẳn câu trước khi hết thời gian chờ (ví dụ mic tắt) thì `rewriteCommitted`
   sửa phần cuối của chữ đã ghi.

"Xóa từ" không còn từ nào trước nó trong câu → `committedDeletes` → `DELETES_PENDING`. Lệnh
này được làm khi không còn chữ đang soạn (`applyCommittedDeletes`), qua hàm thay chữ của Gboard.

## 5. Vì sao "xuống dòng" khó

**Gboard coi "\n" trong giả thuyết như phím Enter**: nó ghi hẳn câu và **tắt mic**. Vì vậy không
thể đưa "\n" thẳng vào chữ đang soạn.

Các cách đã thử và hỏng:

| Cách | Hỏng thế nào |
|---|---|
| Thay "\n" bằng ký tự `U+2028` (LINE_SEPARATOR) trong chữ đang soạn | Nhiều app hiện nó thành một dấu gạch; dòng mới chỉ có thật sau khi Gboard ghi hẳn |
| Bỏ "\n" ở cuối giả thuyết, gõ bù khi Gboard ghi hẳn câu (`restoreLineBreaks`) | Chỉ xuống dòng khi **hết câu nói**, chậm 1–5 giây, lâu hơn nhiều so với 0,75 giây đã cài |
| Gõ bù "\n" rồi để Gboard soạn tiếp | Gboard chèn **dấu cách ở đầu dòng mới**. Phải xóa bằng `trimSpaceAfterLineBreak` |
| So khớp chữ trong ô trước khi gõ bù | Khi ghi hẳn, Gboard có thể **đổi hoa/thường chữ đầu**, nên khớp hỏng ("line break skipped"). Phải so không phân biệt hoa thường |
| Sửa ô nhập bằng `InputConnection` thường | Bộ theo dõi ô nhập của Gboard (InputContextChangeTracker) không biết, nên sau đó ghi đè hoặc nhảy con trỏ |

### Cách đang dùng: ghi hẳn ngay (`trySplit`)

Mọi lệnh sửa ô nhập đi **qua lớp bọc InputConnection của Gboard** và được gắn nhãn "IME tự sửa".
Nhờ vậy Gboard vẫn theo dõi đúng ô nhập:

- Lớp bọc: `pdf`, là trường kiểu `pdf` (tên `u` hoặc `q`) trên lớp `phr` (cha của LatinIme).
- `pdf.g(pdl)` / `pdf.h(pdl)` = beginBatchEdit / endBatchEdit.
- `pdf.s(pdl, int, int, CharSequence, boolean, boolean)` = replaceText (xóa n ký tự trước con
  trỏ rồi chèn).
- `pdf.j` (lớp `pcy`, InputConnectionAction): `e(pdl)` = finishComposingText,
  `h(pdl, int, int)` = setComposingRegion, `b(pdl, CharSequence, int)` = commitText.
- Nhãn: `pdl.a(pdk.b)` (thay đổi do IME).

Các bước:

1. Với mỗi giả thuyết, `commitPoint` tìm **điểm ghi**:
   - ngay sau dấu đã xác nhận cuối cùng: dấu đóng (". , : ?"…), xuống dòng hoặc dấu mở
     (`Result.commitWords`: số từ gốc tới hết cụm đó; `Result.commitEnd`: vị trí trong chữ đã
     đổi). Nếu một lệnh xóa ăn mất dấu cuối thì lấy dấu còn lại trước đó;
   - hoặc, khi phần sau dấu cuối dài quá `EARLY_COMMIT_CHARS` (40) ký tự và chưa bị đổi gì
     (`Result.tailVerbatim`): ngay trước `KEEP_COMPOSING_WORDS` (4) từ cuối (`earlyCommit`).
   - Không bao giờ ghi tới cụm còn chờ ngừng nói (khóa chưa xác nhận trong `pendingKeys`).
2. Khi câu đã đổi có "\n", Gboard được gửi bản **không có "\n" cuối** (`withSeparators`). Nếu
   "\n" nằm giữa câu thì gửi `U+2028`. Runtime ghi nhớ bản gửi (`sentVisible`), bản thật
   (`sentShown`) và điểm ghi (`armedCommitEnd`), đồng thời đặt `splitArmed`.
3. Khi `onUpdateSelection` cho thấy Gboard đang soạn bản đã gửi (bỏ qua dấu cách đầu, **không
   phân biệt hoa/thường**: xem "Xuống dòng chậm" ở mục 7), mở một batch: finishComposing, thay
   bằng chữ thật có "\n" (chỉ khi khác), rồi setComposingRegion cho phần sau điểm ghi (nếu có).
   Phần trước điểm ghi coi như đã ghi hẳn. Chữ ghi hẳn giữ hoa/thường như Gboard đang hiện, trừ
   chữ cái đầu tiên và chữ cái đầu câu, đầu dòng (`caseFrom`). Nếu ngay trước vùng soạn là
   "\n" thì bỏ dấu cách Gboard thêm ở đầu dòng.
4. Nếu giả thuyết chỉ còn các "\n" thì Gboard không có gì để soạn. Khi đó gõ "\n" ngay tại con
   trỏ, đúng chỗ chữ đáng lẽ hiện ra, và xóa một dấu cách thừa đứng ngay trước.

## 6. Sau khi ghi hẳn: phần còn lại là "câu nói mới"

Bộ nhận dạng **vẫn gửi cả câu từ đầu**, kể cả phần đã ghi hẳn. Cách làm hiện tại:

- Khi ghi xong (`committedLine`), ghi nhớ `splitWords` (số từ của câu gốc đã ghi), `splitPhrase`
  (2 từ cuối đã ghi, `ANCHOR_WORDS`), `splitRaw` (câu gốc lúc ghi) và `splitCursor` (chỗ phần
  còn lại bắt đầu trong ô). Con trỏ, vùng đang soạn và `handedText` được đặt ngay theo ô sau khi
  sửa, không chờ `onUpdateSelection`.
- Mỗi giả thuyết sau đó bị **cắt bỏ `splitWords` từ đầu** (`dropWords`). Phần còn lại được xử lý
  như một câu mới. Chữ đứng trước nó là chữ trong ô: nếu chữ đó kết thúc bằng "\n" hoặc dấu kết
  thúc câu thì chữ đầu được viết hoa.
- Bộ nhận dạng có thể sửa từ ở phần đầu, làm số từ lệch đi. `lineEnd` tìm lại `splitPhrase` ở
  quanh vị trí cũ (±3 từ).
- Khóa của các cụm đã xác nhận, chưa xác nhận hay lệnh xóa đều chứa vị trí từ, nên được **đánh số
  lại** (`shiftKeys`). Khóa thuộc phần đã ghi thì bỏ đi. Riêng lệnh xóa đang chờ thì giữ, thêm dấu
  `~` phía trước để không trùng khóa mới.
- Nhờ vậy, nói "xóa từ" ngay sau khi xuống dòng sẽ xóa trong chữ đã ghi (trước hết là chính lần
  xuống dòng).

### Lỗi "nói không ra chữ" (bản +6) và cách sửa

- **Dấu hiệu**: sau khi đã xuống dòng, gửi tin nhắn (hoặc sửa tay, hoặc tắt mic), rồi nói câu mới
  thì không hiện chữ nào. Bật tắt mic cũng không được, phải đổi sang bàn phím khác rồi đổi lại.
  Trong log có dạng `hyp#119 segs=[000 hãy] ... out=[] split=4`.
- **Nguyên nhân**: trạng thái tách dòng chỉ được xóa khi có kết quả cuối, hoặc khi bàn phím đóng.
  Gboard **không phải lúc nào cũng gửi kết quả cuối**, ví dụ khi bấm gửi lúc chữ còn đang soạn. Câu
  mới vì vậy vẫn bị cắt bỏ số từ của câu cũ, nên thành rỗng.
- **Sửa** (`resetUtterance`): bắt đầu lại từ đầu khi gặp một trong các trường hợp sau.
  1. Giả thuyết trước là kết quả cuối, và giờ không còn chữ đang soạn.
  2. Không còn chữ đang soạn, và con trỏ không còn ở `splitCursor` (đã gửi tin, sửa tay, chạm chỗ
     khác). Sau khi chính runtime xóa từ, `splitCursor` được cập nhật theo.
  3. Giả thuyết mới không phải câu cũ nói tiếp (`continuesUtterance`): các từ cuối đã ghi
     (`splitPhrase`) không còn ở chỗ cũ, và chưa tới một nửa số từ cũ còn theo đúng thứ tự (so bằng dãy con chung dài nhất).
  4. Mic bật lại: hình động mic không được vẽ hơn 1 giây rồi vẽ lại, và 1,5 giây qua không có giả
     thuyết nào (`onMicStarted`, gọi từ `GboardVoiceMicIcon.draw`).
  5. Phiên nhập kết thúc: bàn phím ẩn đi hoặc đổi bàn phím (`onSessionEnded`). Trước bản +7 chỉ có
     cách này, nên phải đổi sang bàn phím khác rồi đổi lại mới hết lỗi.

## 7. Gạch chân, mất chữ khi tắt mic, viết hoa đầu dòng

Gạch chân là **vùng chữ đang soạn** (composing). Gboard gốc giữ cả câu nói ở trạng thái này tới
khi có kết quả cuối, vì bộ nhận dạng còn có thể sửa bất kỳ từ nào trong câu. Chữ nhìn thấy chính
là chữ trong ô. Từ bản +7 (lần 2), runtime ghi hẳn tới mỗi dấu đã xác nhận và ghi hẳn sớm chữ dài
(mục 5), nên chỉ vài từ cuối còn gạch chân. Theo log, bộ nhận dạng thường chỉ sửa 1–2 từ cuối,
có lần 4 từ, nên giữ 4 từ cuối đang soạn là đủ.

### Mất chữ khi bấm nút mic để tắt

- **Dấu hiệu** (bản +7 lần 1): nói một câu dài 3–4 dòng rồi bấm nút mic thì chỉ còn khoảng một
  dòng cuối. Chạm vào văn bản để dừng mic thì không bị.
- **Nguyên nhân**: khi bấm mic, Gboard báo hết giọng nói (`fI()` gửi `yvz` loại 3) cho bộ giải mã
  native (`fzg` = Delight5DecoderWrapper → `Decoder.onVoiceTranscription`). Bộ giải mã thay cả
  vùng đang soạn bằng chỉ khoảng 40 ký tự cuối (9–10 từ) rồi ghi hẳn. Việc này **không đi qua**
  hook `onVoiceResult`. Trong log: `update sel=124,124 cand=0,124` rồi `update sel=42,42
  cand=-1,-1`. Ba lần thử giữ lại 41–44 ký tự.
- **Sửa**:
  1. Ghi hẳn sớm (mục 5): vùng đang soạn ít khi dài quá 40 ký tự cộng 4 từ, nên gần như không
     còn gì để mất.
  2. `repairCommit`: khi `onUpdateSelection` cho thấy vùng đang soạn vừa được ghi hẳn và vùng cũ
     dài đúng bằng chữ đã gửi Gboard (`handedText`, cho phép thêm 2 dấu cách đầu), đọc lại chữ
     trong ô:
     - chỉ còn phần cuối của chữ đã gửi: thay bằng chữ đã gửi đầy đủ. Không làm khi con trỏ
       nằm giữa chữ đó (người dùng chạm vào văn bản);
     - đủ chữ nhưng khác hoa/thường ở chữ cái đầu tiên hoặc đầu câu, đầu dòng: sửa lại theo
       `caseFrom`. Các chữ khác giữ như Gboard hiện.
     - Văn bản đứng ngay sau "\n" thì bỏ dấu cách Gboard thêm ở đầu.

### Câu bị lặp khi tắt mic (bản +13 trở về trước)

- **Dấu hiệu**: đọc "Thế lớp discovery 1 thì học vào buổi nào em", bấm tắt mic thì ra "Thế lớp
  discovery 1 thì học Thế lớp discovery 1 thì học vào buổi nào em". Bấm gửi luôn thì không bị. Câu
  tối đa 40 ký tự, chưa có dấu, cũng không bị.
- **Nguyên nhân**: khi tắt mic, bộ giải mã native ghi ra **giả thuyết cuối cùng nó được gửi**. Runtime
  ghi hẳn phần đầu câu (`trySplit`) mà không báo cho nó, nên nếu sau đó không có giả thuyết nào nữa,
  nó ghi lại cả câu vào chỗ phần còn đang soạn. Trong log: `commit: committed […]`, rồi `update
  sel=43,43 cand=28,43`, rồi `update sel=71,71 cand=-1,-1` (dài thêm đúng 28 ký tự đã ghi hẳn). Có dấu
  ở cuối ("… chấm hỏi") cũng bị: không còn gì đang soạn nhưng cả đoạn được gõ thêm lần nữa.
- **Sửa**:
  1. `heldHead`/`heldRest` nhớ phần đã ghi hẳn mà bộ giải mã còn giữ. `onMicStopping` (đầu
     `LatinIme.fI()`) gửi cho nó chỉ phần còn đang soạn, ngay trước khi nó được báo hết giọng nói. Chỉ
     làm khi ô nhập vẫn kết thúc bằng chữ đó (chưa gửi tin, chưa sửa tay).
  2. Dự phòng: trong 2 giây sau khi tắt mic, nếu chữ vẫn bị ghi lặp thì `repairCommit` hoặc
     `removeRepeat` cắt phần lặp (`withoutRepeat` so theo từ, bỏ qua dấu và hoa/thường vì Gboard có
     thể thêm dấu khi ghi).
- Không gửi lại ngay lúc ghi hẳn: bộ giải mã viết hoa chữ đầu của phần nhận được ("vào" → "Vào"), sẽ
  lộ ra trong tin nhắn gửi luôn mà không tắt mic.

### Chữ đầu dòng không được viết hoa

- **Nguyên nhân 1**: hai giả thuyết tới cách nhau khoảng 26 ms, trước khi `onUpdateSelection`
  báo Gboard đã soạn giả thuyết đầu. Runtime đọc lại chữ trước vùng soạn (`before`) và thấy cả
  từ vừa soạn (`before=[…cùng, Toàn]`), nên tưởng đang giữa câu và không viết hoa.
  **Sửa**: `handedSinceUpdate`. Nếu đã gửi giả thuyết mà chưa có `onUpdateSelection` thì coi như
  Gboard đang soạn nó, giữ nguyên `before` cũ.
- **Nguyên nhân 2**: khi tự ghi hẳn kết quả cuối, Gboard đổi chữ đầu dòng thành chữ thường. Đã
  soạn "Ngoài ra…" sau "\n" nhưng trong ô còn "ngoài ra…". **Sửa**: `repairCommit` và `trySplit`
  viết hoa lại chữ cái đầu câu, đầu dòng (`caseFrom`).

### "Xuống dòng" chậm 1–4 giây

- **Dấu hiệu** (bản +7 lần 2): nói "xuống dòng" thì 1–4 giây sau mới xuống dòng. Các dấu khác
  hiện ngay.
- **Nguyên nhân**: Gboard **tự đổi hoa/thường** chữ nó đang soạn. Nó hạ chữ hoa mà bộ nhận dạng
  đặt giữa câu ("Nhưng" → "nhưng", "Tôi" → "tôi"), và tự chọn hoa/thường cho chữ đầu theo cách
  nó đọc chữ phía trước, không tính "\n": "Tôi" → "tôi" ở đầu dòng, "phải" → "Phải" ở giữa câu.
  `trySplit` so khớp phân biệt hoa/thường nên cứ chờ (`commit waits`). Trong log, 79/103 lần chờ
  chỉ khác nhau ở hoa/thường. Các dấu khác nằm sẵn trong chữ đang soạn nên vẫn hiện ngay. Riêng
  "\n" chỉ được gõ khi ghi hẳn, nên phải đợi tới kết quả cuối (`restoreLineBreaks`).
- **Sửa**: so khớp không phân biệt hoa/thường. Khi ghi hẳn, `caseFrom` giữ hoa/thường của Gboard
  cho chữ giữa câu, dùng hoa/thường của runtime cho chữ cái đầu tiên và đầu câu, đầu dòng.
  `applyCommittedDeletes` ("xóa từ") cũng so phần cuối ô nhập không phân biệt hoa/thường.

## 8. Icon mic kiểu SwiftKey

- `VoiceSolidPulsatingAnimationView` (nhãn `.voice-active-mic-circle`) chỉ hiện khi mic đang
  nghe. Các trường: `c` mức âm (0–100, bắt đầu ở 100), `f` bán kính nghỉ, `i` màu.
- Hàm móc tự vẽ: hình tròn to bằng nút mic lúc chưa bật (nhãn `.background-icon.for-mic`), bên
  trong có 4 chấm gợn sóng khi đang nghe. Các chấm thành 4 vạch nhảy theo giọng khi đang nói (mức
  âm vượt nền ồn, hoặc vừa có giả thuyết). Glyph mic của Gboard (`.icon.for-voice-animation-icon`)
  bị ẩn.
- Màu: hình tròn lấy màu `i` của Gboard. Chấm và vạch màu xanh nhạt `#A2C2F7` trên nền tối, xanh
  đậm `#0B57D0` trên nền sáng. Hình vẽ bằng code, không chép tài nguyên của SwiftKey.
- Mỗi 5 giây ghi log `mic icon level=… speaking=… radius=… button=…`.

## 9. Gỡ lỗi

- Log: `/sdcard/Android/data/gboardsamsung.com.google.android.inputmethod.latin/files/voice-punct.log`
  (quá 1 MB thì tự xóa). Lấy về bằng
  `timeout 60 adb -s <máy> shell cat <đường dẫn trên>`.
- Các dòng quan trọng:
  - `hyp#N segs=[ddd chữ gốc] cand=a,b before=[…] pending=… out=[chữ gửi Gboard] split=W`.
    Ba chữ số là cờ d/e/k của đoạn: `1` đầu tiên = kết quả cuối. `split=W` là số từ đã ghi hẳn.
  - `fire keys=[…] out=[…]`: đã ngừng nói, các khóa được xác nhận.
  - `commit: committed […] composing […] words=W`: ghi hẳn thành công (tới dấu, xuống dòng hoặc
    trước 4 từ cuối của chữ dài).
  - `commit waits: composing […] sent […]`: Gboard chưa soạn xong bản đã gửi, sẽ thử lại.
  - `repaired commit: […] -> […] viaGboard=…`: Gboard ghi hẳn thiếu chữ hoặc đổi hoa/thường, đã
    đặt lại chữ đã gửi.
  - `mic stopping: decoder handed […] without […]`: tắt mic, bộ giải mã chỉ còn giữ phần đang soạn.
  - `removed repeat […]`: chữ vẫn bị ghi lặp, đã xóa phần lặp.
  - `new utterance (lý do)`: trạng thái câu nói được làm lại từ đầu.
  - `deleted N word(s) …`, `restored line breaks …`, `trimmed N space(s) …`.
- Khi máy không cho xem giao diện (app riêng tư), chỉ dựa vào log này, không chụp màn hình.

### Kịch bản thử trên máy sau mỗi lần sửa

1. Nói một câu dài 3–4 dòng, không đọc dấu: chỉ vài từ cuối gạch chân. Bấm nút mic để tắt: câu
   còn đủ.
2. Nói "… chấm", "… phẩy", "… hai chấm" rồi ngừng: dấu hiện ra, chữ phía trước hết gạch chân.
3. Nói "… xuống dòng" rồi ngừng: xuống dòng ngay (khoảng 0,75 giây), mic vẫn bật.
4. Nói tiếp ở dòng mới: chữ đầu viết hoa, không có dấu cách ở đầu dòng. Bấm Enter tay rồi nói
   cũng vậy.
5. Câu có "nhưng", "tôi" ở giữa câu: vẫn viết thường.
6. "Xóa từ" ngay sau một dấu hoặc sau "xuống dòng": xóa đúng dấu hoặc lần xuống dòng đó trước.
7. Bấm gửi lúc chữ còn gạch chân, rồi nói câu mới: vẫn ra chữ.
8. Chạm vào văn bản để dừng mic: chữ còn đủ, con trỏ ở chỗ chạm.
9. Nói một câu hơn 40 ký tự, chờ phần đầu hết gạch chân, bấm tắt mic: câu chỉ có một lần. Làm lại với
   câu kết thúc bằng "chấm hỏi". Rồi thử bấm gửi luôn, không tắt mic.
10. Trong log không còn `commit waits` lặp lại nhiều lần cho cùng một câu.

## 10. Bẫy khi build tay

- Bản cài thử được build bằng cách ghép smali (`smali-only`, các thư mục `smali`…`smali_classes8`).
  Khi chép smali mới của extension, **đừng dùng glob `smali*` của zsh mà không kiểm tra**. Có lần
  dòng báo lỗi "no matches found" bị lấy làm tên thư mục đích, nên nhiều lớp không được chép. Hậu
  quả là `NoClassDefFoundError …$$ExternalSyntheticBackport0` và màn hình "Nhập liệu bằng giọng nói
  nâng cao" báo không khả dụng. Cách tránh: kiểm tra từng thư mục bằng `[ -e ]`, so file bằng
  `cmp`, in danh sách CHANGED/ADDED.
- Móc `onDraw` của mic nằm trong `smali_classes2`. Sửa móc đó thì phải dựng lại `classes2.dex`.
- Version hiển thị (`4.22.0+N`) nằm ở 3 chỗ: `gradle.properties` (`patchRevision`),
  `GboardPatchesSettingsActivity.smali` (sửa tay) và `res/xml/setting_about.xml`.

## 11. Lịch sử

| Bản | Thay đổi |
|---|---|
| +1, +2 | Đổi cụm thành dấu sau khi ngừng nói, "xóa từ" |
| +5 (`0b7fa04`) | "Xuống dòng" tách dòng ngay qua lớp bọc InputConnection của Gboard, mic không tắt; icon mic kiểu SwiftKey |
| +6 | Icon mic to bằng nút mic, chấm và vạch màu xanh nhạt kiểu SwiftKey |
| +7 | Sau khi xuống dòng, phần sau là câu mới (cắt theo từ, đánh số lại khóa). Làm lại trạng thái khi gửi tin, dời con trỏ, câu khác hẳn hoặc mic bật lại. Sửa lỗi nói không ra chữ |
| +7 (lần 2) | Ghi hẳn chữ trước mỗi dấu đã xác nhận, ghi sớm chữ dài (chỉ 4 từ cuối còn gạch chân). Sửa mất chữ khi bấm tắt mic (`repairCommit`), chữ đầu dòng không viết hoa |
| +7 (lần 3) | "Xuống dòng" xuống ngay: so khớp chữ đang soạn không phân biệt hoa/thường; giữ hoa/thường của Gboard trừ chữ đầu câu, đầu dòng (`caseFrom`); bỏ dấu cách ở đầu dòng khi ghi hẳn |
| +14 | Tắt mic không còn ghi lặp phần câu đã ghi hẳn (`onMicStopping`, `withoutRepeat`) |
