# คิดครับ สำหรับ Android (KhitKrub for Android)

แอปตารางคำนวณภาษาไทยสำหรับ **Android 11 ขึ้นไป** (`minSdk = 30`, `targetSdk = 35`, เวอร์ชันปัจจุบัน `0.20.0-android.7`) เปิด แก้ไข และบันทึกไฟล์ `.xlsx` / `.xls` / `.xlsb` / `.ods` / `.csv` / `.tsv` พัฒนาต่อยอดจากซอร์สโค้ดและเอนจินตารางคำนวณของ **ผศ.ชานนท์ สาระสุข (@chanonss)** ในโครงการต้นทาง [chanonss/kruboffice-desktop](https://github.com/chanonss/kruboffice-desktop) (`sources/khitkrub` v0.20.0) ด้วยสถาปัตยกรรมเดียวกับ [เขียนครับ สำหรับ Android](https://github.com/nathaphanm-cloud/khiankrub-android): **Native Kotlin + Jetpack Compose + Rust Engine ผ่าน UniFFI**

<p align="center"><img src="docs/images/khitkrub-android-tablet.png" alt="คิดครับบนแท็บเล็ต Android: ตารางยอดขายร้านกาแฟพร้อมแถบข้อมูล สเกลสี เส้นขอบ และแผนภูมิแท่ง" width="90%"></p>

---

## ดาวน์โหลดไฟล์ติดตั้ง APK

เผยแพร่ชุดล่าสุดที่ **[Release v0.20.0-android.7](https://github.com/nathaphanm-cloud/khitkrub-android/releases/tag/v0.20.0-android.7)** · อ่านประวัติการเปลี่ยนแปลงใน **[CHANGELOG.md](CHANGELOG.md)**

| ไฟล์ APK | เหมาะสำหรับเครื่อง | ขนาด | ดาวน์โหลด |
| :--- | :--- | ---: | :--- |
| **`KhitKrub-0.20.0-android.7-arm64-v8a.apk`** | **มือถือ / แท็บเล็ต Android 11+ ทั่วไป (แนะนำ)** | ~64 MB | **[ดาวน์โหลด APK (arm64-v8a)](https://github.com/nathaphanm-cloud/khitkrub-android/releases/download/v0.20.0-android.7/KhitKrub-0.20.0-android.7-arm64-v8a.apk)** |
| `KhitKrub-0.20.0-android.7-armeabi-v7a.apk` | เครื่อง ARM 32-bit รุ่นเก่า | ~58 MB | [ดาวน์โหลด APK (armeabi-v7a)](https://github.com/nathaphanm-cloud/khitkrub-android/releases/download/v0.20.0-android.7/KhitKrub-0.20.0-android.7-armeabi-v7a.apk) |
| `KhitKrub-0.20.0-android.7-x86_64.apk` | Emulator / แท็บเล็ต x86_64 | ~67 MB | [ดาวน์โหลด APK (x86_64)](https://github.com/nathaphanm-cloud/khitkrub-android/releases/download/v0.20.0-android.7/KhitKrub-0.20.0-android.7-x86_64.apk) |
| `KhitKrub-0.20.0-android.7-universal.apk` | รวมทุกสถาปัตยกรรม | ~108 MB | [ดาวน์โหลด APK (Universal)](https://github.com/nathaphanm-cloud/khitkrub-android/releases/download/v0.20.0-android.7/KhitKrub-0.20.0-android.7-universal.apk) |
| `SHA256SUMS.txt` | ไฟล์ตรวจสอบความถูกต้อง (SHA-256) | — | [ดาวน์โหลด SHA256SUMS.txt](https://github.com/nathaphanm-cloud/khitkrub-android/releases/download/v0.20.0-android.7/SHA256SUMS.txt) |

> **การลงนาม APK:** ลงนามด้วย release keystore ของโครงการ (RSA 4096, APK Signature Scheme v1/v2/v3) ชื่อผู้ลงนาม `CN=KhitKrub Android` · SHA-256 ของใบรับรอง `eb9f3b9a88b8c7cd93de563e92f45e5a13f0e5ff95955bb5cc26682cf5a48981` ใช้คีย์เดียวกันทุกรุ่น จึงติดตั้งรุ่นใหม่ทับรุ่นเดิมได้โดยข้อมูลไม่หาย
> **ทำไมไฟล์ `.apk` อยู่นอกรายการโฟลเดอร์:** GitHub จำกัดขนาดไฟล์ใน Git ไม่เกิน 100 MB จึงเก็บไฟล์ `.apk` ไว้ใน **GitHub Releases** แทน

## ความสามารถเด่น

- **ตารางลื่นไหล แสดงผลตรงกับไฟล์ Excel:** สีพื้น สีและแบบตัวอักษร การจัดแนว ตัดข้อความ เซลล์ผสาน ข้อความล้นเข้าเซลล์ว่างข้างเคียงแบบ Excel และ **เส้นขอบ** (ทึบ ประ จุด เส้นคู่ ตามสีและความหนาในไฟล์)
- **รูปแบบตามเงื่อนไข (Conditional Formatting):** คำนวณด้วยเอนจินเดียวกับเดสก์ท็อป แสดงสีพื้น/สีตัวอักษร/ตัวหนาตามกฎ **สเกลสี** **แถบข้อมูล (Data Bar)** และ **ชุดไอคอน** (ลูกศร จุดสี แท่ง)
- **แผนภูมิและรูปภาพ:** แผนภูมิแท่ง เส้น พื้นที่ วงกลม โดนัท และกระจาย วาดจากคำสั่งวาดของเอนจิน `gridcraft-chart` พร้อมป้ายภาษาไทย อัปเดตทันทีเมื่อแก้ข้อมูล และแสดงรูปภาพ PNG/JPEG ในไฟล์ตามตำแหน่งที่วางไว้
- **พิมพ์ไทยและคีย์บอร์ดสมบูรณ์:** พิมพ์ในแถบสูตรด้านบน (ไม่มีช่องลอยบังตาราง) ซึ่งขยายได้หลายบรรทัดสำหรับข้อความยาว รองรับ Gboard / คีย์บอร์ดไทย / พิมพ์ด้วยเสียง (ดับเบิลแทปเซลล์ แตะแถบสูตร หรือกดปุ่มแป้นพิมพ์)
- **คีย์บอร์ดภายนอก:** ลูกศร (`Shift` เพื่อเลือกช่วง), `Enter` / `Tab`, `Delete`, `F2`, `PageUp` / `PageDown`, `Ctrl+C/X/V/Z/Y/S/O/F/A/B/I/U/D/R`, `Ctrl+Home/End` และพิมพ์ทับเซลล์ได้ทันทีโดยไม่ต้องเข้าโหมดแก้ไขก่อน
- **ทัชสกรีนและเมาส์บนแท็บเล็ต:** ลากเลื่อน ซูมสองนิ้ว กดค้างแล้วลากเพื่อเลือกช่วง (เปิดเมนูให้เมื่อปล่อย), คลิกเมาส์เลือกเซลล์ / ลากเลือกช่วง / `Shift+คลิก`, **คลิกขวาเปิดเมนู**, ล้อเมาส์เลื่อน และ `Ctrl+ล้อ` ซูม
- **แถบเครื่องมือ:** ตัด/คัดลอก/วาง, ขนาดตัวอักษร, `B` `I` `U` `S`, สีตัวอักษรและสีพื้น, จัดแนว, ตัดข้อความ, ผสานและจัดกึ่งกลาง, รูปแบบตัวเลข (รวม **สกุลเงินบาท** และ **วันที่แบบยาว (ไทย)** `30 ธันวาคม 2569`), เปอร์เซ็นต์, คั่นหลักพัน, เพิ่ม/ลดทศนิยม, ผลรวมอัตโนมัติ และค้นหาและแทนที่
- **แถว คอลัมน์ และชีต:** แทรก/ลบแถวและคอลัมน์, เรียงข้อมูล ก → ฮ / ฮ → ก, เพิ่ม เปลี่ยนชื่อ และลบชีต (กดค้างที่แท็บชีต), ตรึงแถวบนสุด, ปรับความกว้างคอลัมน์อัตโนมัติ, ซ่อน/แสดงเส้นตาราง และโหมดอ่านอย่างเดียว
- **ไฟล์ผ่าน Storage Access Framework:** เปิดไฟล์จากในแอป หรือจาก Files / LINE / Gmail / Drive (`Open with`), **บันทึก (`Ctrl+S`) ทับไฟล์เดิม**, บันทึกเป็นไฟล์ใหม่, ส่งออก **PDF / CSV** ไปที่ `Downloads/KhitKrub`, แชร์ไฟล์ และเปิดไฟล์ที่ใส่รหัสผ่าน
- **คลิปบอร์ดระบบ:** คัดลอกจากคิดครับไปวางในแอปอื่นได้ (ข้อความคั่นด้วย Tab) และวางข้อความจากแอปอื่นลงตารางได้ ส่วนการคัดลอกภายในแอปเก็บสูตรและรูปแบบไว้ครบ
- **ไม่ทำงานหาย:** จำรายการไฟล์ล่าสุด การซูม และการตั้งค่า ถ้าออกจากแอปตอนยังไม่ได้บันทึก จะเก็บฉบับร่างไว้ให้กู้คืนจากหน้าแรก

## โครงสร้างโปรเจกต์

- `engine/` — Rust workspace ของคิดครับ (`gridcraft-*`) จาก `kruboffice-desktop/sources/khitkrub` + bridge crate ใหม่ `crates/khitkrub-ffi` ด้วย `uniffi = "0.33"`
- `krub-ui/` — ไลบรารีที่ใช้ร่วมกันของ KrubOffice (`kruboffice-desktop/sources/krub-ui`) ที่เอนจินอ้างถึงผ่าน `../krub-ui`
- `android/` — โปรเจกต์ Android (Kotlin + Jetpack Compose); ไลบรารี JNI อยู่ใน `app/src/main/jniLibs/` (สร้างตอน build)
- `CHANGELOG.md` — บันทึกการเปลี่ยนแปลงของแต่ละเวอร์ชัน
- `build-apk.sh` — สคริปต์ทดสอบ คอมไพล์ และแพ็ก APK ใหม่ทั้งโปรเจกต์

## สัญญาอนุญาต (Licensing)

- โค้ด Android (Kotlin / Jetpack Compose) และ Rust UniFFI bridge (`engine/crates/khitkrub-ffi`) ใช้สัญญาอนุญาต **Apache License 2.0** ([LICENSE](LICENSE), [NOTICE](NOTICE))
- เอนจินตารางคำนวณต้นน้ำ (`engine/`) และ `krub-ui/` จาก KhitKrub / kruboffice-desktop / GridCraft ใช้สัญญาอนุญาต **`MIT OR Apache-2.0`** (ดู `engine/NOTICE` และ `engine/ATTRIBUTION.md`)
- คิดครับ สำหรับ Android ไม่ใช่ผลิตภัณฑ์ของ ArtCraft และไม่เกี่ยวข้องกับ Microsoft

## วิธีคอมไพล์ซ้ำด้วยตนเอง

```bash
./build-apk.sh
```

ต้องติดตั้ง Rust (`aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`), `cargo-ndk`, JDK 17 และ Android SDK/NDK (API 34, NDK 27) โดยสคริปต์อ่านตัวแปรจาก `~/android/env.sh` (`JAVA_HOME`, `ANDROID_HOME`, `ANDROID_NDK_ROOT`) ถ้าต้องการลงนามด้วยคีย์ของตัวเอง ให้สร้าง `~/android/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) หรือชี้ตำแหน่งด้วย `KHITKRUB_KEYSTORE_PROPERTIES` ถ้าไม่มีไฟล์นี้จะลงนามด้วย debug keystore
