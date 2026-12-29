# บันทึกการเปลี่ยนแปลง (Changelog)

การเปลี่ยนแปลงสำคัญทั้งหมดของ **คิดครับ สำหรับ Android (KhitKrub for Android)** (พัฒนาต่อยอดจาก [chanonss/kruboffice-desktop](https://github.com/chanonss/kruboffice-desktop))

---

## [0.20.0-android.2] - 2026-12-29

### เพิ่ม (Added)
- **แผนภูมิ:** `chart_ops` ใน `khitkrub-ffi` ส่งคำสั่งวาดของ `gridcraft-chart` (สี่เหลี่ยม เส้น รูปหลายเหลี่ยม ส่วนของวงกลม วงกลม ข้อความ) ให้ `drawChart` (`SheetDraw.kt`) วาดด้วย Compose พร้อมข้อความไทยและการหมุนป้ายแกน
- **รูปภาพ:** `objects` / `image_bytes` แสดงรูป PNG/JPEG ในชีตตามตำแหน่งยึด (`Anchor`)
- **เส้นขอบ:** `CellView.border_*` (ความหนา สี และแบบเส้น ทึบ/ประ/จุด/คู่)
- **รูปแบบตามเงื่อนไข:** ใช้ `gridcraft_engine::cf::CfCache` ของเอนจิน: สไตล์ตามกฎ สเกลสี แถบข้อมูล ชุดไอคอน และซ่อนค่า
- **ARM 32-bit:** เพิ่ม `armeabi-v7a` และ APK แบบ Universal
- **Release keystore:** ลงนามด้วยคีย์ RSA 4096 ของโครงการ (v1/v2/v3) อ่านจาก `~/android/keystore.properties` ที่อยู่นอก Git

### การทดสอบ (Verification)
- `cargo test -p khitkrub-ffi`: 2 ชุด (`set_read_save_roundtrip`, `sample_has_chart_borders_and_cf`) ผ่านทั้งหมด
- เปิดตัวอย่าง “ยอดขายร้านกาแฟ” บน Android 14 emulator (x86_64, Pixel Tablet): แสดงแถบข้อมูล สเกลสี เส้นขอบคู่ และแผนภูมิแท่งถูกต้อง
- `apksigner verify` ผ่าน

---

## [0.20.0-android.1] - 2026-12-29

### เพิ่ม (Added)
- รุ่นแรก: Kotlin + Jetpack Compose + Rust (`gridcraft-engine` v0.20.0) ผ่าน UniFFI
- ตาราง แถบสูตร แถบเครื่องมือ แท็บชีต คีย์บอร์ดไทยและคีย์บอร์ดภายนอก เมาส์ ทัชสกรีน
- เปิด/บันทึกผ่าน Storage Access Framework, ส่งออก PDF/CSV, แชร์ไฟล์, คลิปบอร์ดระบบ, ไฟล์ล่าสุด และกู้คืนฉบับร่าง
