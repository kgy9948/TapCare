# Changelog

## 1.8.0 (2027-01-02) — 어젯밤 · 바꾸기 전후 · 충전 버릇 · Last night, before and after, charging habits
- **어젯밤** (배터리 탭 · 홈): 자는 동안 배터리가 얼마나 닳았는지, 평소 밤과 견줘 어떤지, 밤새 어떤 앱이 돌았는지 보여 드립니다. 그 밤에만 유난히 오래 돈 앱은 맨 위에 나옵니다. 최근 일주일의 밤을 골라 볼 수 있습니다
- **바꾸기 전과 후**: 앱을 새로 깔거나 업데이트한 뒤 배터리가 정말 더 닳는지 내 기록으로 견줍니다. 밝기를 낮춘 것처럼 직접 바꾼 일도 적어 둘 수 있습니다. 기록이 모자라면 '아직 몰라요'라고 알려 드립니다
- **충전 버릇**: 보통 몇 %에서 꽂고 뽑는지, 100% 로 오래 꽂혀 있는지, 뜨겁게 충전하는지 보고 배터리가 오래가는 방법 한 가지를 알려 드립니다
- **남은 시간**: 지금처럼 쓰면 언제까지 쓸 수 있는지 홈과 배터리 탭에 나옵니다
- **지우기 전에 열어 보기**: 정리할 파일 옆의 눈 모양을 누르면 어떤 파일인지 볼 수 있습니다
- **배터리 기록 내보내기**: 설정에서 CSV 파일로 저장합니다
- 실험실 **그때까지 버틸까** (기본 꺼짐): 정한 시각에 배터리가 몇 % 남을지 어림합니다. 평소와 다르게 쓰면 빗나갑니다
- **영어**: 한국어로만 나오던 화면을 모두 영어로도 볼 수 있습니다

고친 것
- 중복 파일을 모두 골라 지워도 마지막 한 벌은 항상 남습니다. 지우기 직전에 내용이 정말 같은지 다시 확인합니다
- 빈 폴더는 지우는 순간에도 비어 있을 때만 지웁니다. 그사이 파일이 생긴 폴더는 그대로 둡니다
- 휴지통 목록이 망가지거나 앱을 다시 설치해도 휴지통에 남은 파일을 다시 찾아 줍니다. 되돌릴 자리에 같은 이름이 있으면 덮어쓰지 않습니다
- 하루가 지나지 않은 임시 파일은 정리 목록에서 뺐습니다. 받고 있는 파일이 지워지지 않습니다
- Android 14 이상은 앱이 다른 앱을 끝내지 못하게 막는데도 '정리했어요'라고 나오던 것을 고쳤습니다. Shizuku 를 허용하면 실제로 끝내고, 끝난 앱만 셉니다

---
- **Last night** (Battery tab, Home): how much the battery drained while you slept, how that compares with your usual nights, and which apps kept running. An app that ran much longer only that night comes first. Pick any night of the last week
- **Before and after a change**: compare from your own log whether the battery really drains faster since you installed or updated an app. You can also note your own changes, like lowering the brightness. With too little data it says so
- **Charging habits**: the levels you usually plug in and unplug at, time spent at 100% and hot charges, with one tip that makes the battery last
- **Time left**: Home and Battery show how long the battery lasts at the current pace
- **Look before you delete**: tap the eye next to a file to see what it is
- **Export the battery log** as a CSV file in Settings
- Labs: **Will it last until then?** (off by default) estimates the level at a time you pick. It is off when you use the phone differently than usual
- **English**: pages that were Korean only are now in English too

Fixed
- The last copy of a duplicate always stays, even if you select them all. The contents are compared again right before deleting
- Empty folders are deleted only if they are still empty at that moment
- Files in the trash are found again if the trash list breaks or the app is reinstalled. Restoring never overwrites a file with the same name
- Temporary files less than a day old are no longer offered for clean-up, so a running download is safe
- Android 14 and later do not let an app end other apps, yet TapCare said it had. With Shizuku allowed it now really ends them and counts only those that ended

## 1.7.1 (2026-12-26) — Android 개발자 확인 안내 · Android developer verification notice
- 앱을 켜면 Google 의 'Android 개발자 확인' 제도를 알려 주는 안내가 나옵니다. 이번만 닫기 · 다음 업데이트까지 닫기 · 평생 보지 않기 중에서 고르고, 설정에서 다시 볼 수 있습니다

---
- A notice about Google's Android developer verification appears when the app opens. Close it once, until the next update or for good; Settings can bring it back

## 1.7.0 (2026-12-25) — 새 이름 TapCare · New name: TapCare
- **이름이 TapCare 로 바뀌었습니다** (옛 이름 TaskNow). 설정과 기록은 그대로 이어집니다. 배터리 기록, 휴지통, 위젯, 허용해 둔 권한도 그대로입니다.
- **새 아이콘 · 시작 화면 · 색**: 아이콘과 시작 애니메이션을 새로 그리고, 버튼과 강조 색을 맞췄습니다.

---
- **TaskNow is now called TapCare.** Settings and history carry over, with your battery history, trash, widget and the permissions you allowed.
- **New icon, start animation and colours**: buttons and highlights now match the new icon.

## 1.6.0 (2026-12-22) — 부팅 애니메이션 · Startup animation
- **앱을 켤 때 짧은 부팅 애니메이션**: 배터리가 그려지고 차오릅니다. 이어서 로고 자리에서 원이 열리며 바로 앱 화면이 나옵니다 (약 1.5초)
- **끄기**: 설정 › 테마 의 부팅 애니메이션 스위치. 화면을 누르면 건너뛰고, 휴대폰의 애니메이션을 꺼 두었으면 나오지 않습니다

---
- **A short startup animation**: the battery is drawn and fills up, then a circle opens from the logo onto the app (about 1.5 s)
- **Turn it off** with the switch in Settings › Theme. Tap the screen to skip it. It does not play when animations are off on the phone

## 1.5.0 — 2026-12-18
- 새 기능: **처음 설정 마법사** — 처음 켤 때 5단계로: ① 모양 (테마 자동 · 심플 라이트 · 심플 다크, 언어 자동 · 한국어 · English) → ② 권한 (사용 정보 접근 · 정밀 분석(Shizuku 로 허용 또는 adb 명령 복사) · 모든 파일 접근 · 알림 — 각각 왜 필요한지와 허용 상태) → ③ 핵심 옵션 (배터리 기록 간격 · 휴지통 사용 · 메모리 정리에 시스템 앱 포함 · 홈 화면 위젯) → ④ 🧪 실험실 (켤 수 있고, 시스템 튜닝은 원래의 경고 창을 그대로 거침) → ⑤ 요약
  - 모든 단계 건너뛰기 가능, 지금 값이 그대로 보여 아무것도 안 고르면 동작이 바뀌지 않음. 한 번 뜨면(중간에 닫아도) 다시 뜨지 않고, 업데이트해도 다시 뜨지 않음
  - **설정 › 처음 설정 다시** 로 언제든 다시 열기
- 새 기능: **언어 선택** (설정 · 처음 설정) — 자동(폰 언어) · 한국어 · English. 실험실 알림도 고른 언어로 (예전 화면 일부는 아직 한국어로만)

---

- New: **First-run setup** — 5 steps the first time you open TaskNow: ① Look (theme auto / simple light / simple dark, language auto / 한국어 / English) → ② Permissions (usage access, deep analysis via Shizuku or a copied adb command, all files access, notifications — each with why it's needed and whether it's allowed) → ③ Key options (battery log interval, use trash, include system apps in memory cleanup, home screen widget) → ④ 🧪 Labs (turn things on; system tuning still goes through its full warning dialog) → ⑤ Summary
  - Every step can be skipped and shows the current values, so changing nothing changes nothing. It shows once (even if you close it halfway) and doesn't come back after updates
  - **Settings › Run setup again** opens it any time
- New: **Language choice** (Settings and setup) — auto (phone language), 한국어 or English. Labs notifications follow it too (some older screens are still Korean only)

## 1.4.0 — 2026-12-18
- 🧪 실험실 새 기능: **화면 켜면 대기 소모 알림** — 화면이 30분 넘게 꺼져 있었다면 켤 때 그동안 쓴 배터리 · 시간당 소모 · 정상 여부를 알림
- 🧪 실험실 › **시스템 튜닝** (새 칸 · 모두 기본 꺼짐) — Android 설정 값을 직접 바꾸는 실험. 켤 때 경고 창(바꾸는 키 · 지금 값 → 새 값 · 생길 수 있는 문제 · 되돌리는 법)에서 '이해했고 켭니다'를 눌러야 켜지고, 바꾸기 전 원래 값을 저장해 끄면 정확히 되돌림 (원래 없던 값은 지움). 원래 값을 읽지 못하면 아무것도 바꾸지 않음
  - **애니메이션 빠르게 (0.5배)** — `window_animation_scale` · `transition_animation_scale` · `animator_duration_scale` → 0.5 (바로 적용)
  - **캐시된 앱 일시 정지 (강제)** — `cached_apps_freezer` → enabled (Android 11+, 다시 시작해야 적용, 켤 때 '켭니다' 입력 확인)
  - **블루투스 항상 검색 끄기** — `ble_scan_always_enabled` → 0 (바로 적용)
  - 필요한 권한 `WRITE_SECURE_SETTINGS` 는 PC 의 adb 명령(복사 버튼) 또는 'Shizuku 로 허용'으로 한 번 — 없으면 켤 수 없음
  - **실험실 › 모두 되돌리기** — 바꾼 설정을 모두 원래 값으로 되돌리고 실험 기능을 모두 끔. **되돌리는 명령 복사** — 앱을 지운 뒤에도 PC 에서 되돌릴 수 있는 adb 명령

---

- 🧪 New in Labs: **Standby drain report on screen on** — if the screen was off for over 30 minutes, tells you the battery used, drain per hour and whether that's normal
- 🧪 Labs › **System tuning** (new section, all off by default) — experiments that change Android settings directly. A warning dialog shows the keys, current → new values, possible problems and how to undo; nothing changes until you press 'I understand, turn on'. The original values are saved first and put back exactly when you turn it off (values that didn't exist are deleted). If the current value can't be read, nothing is changed
  - **Faster animations (0.5x)** — `window_animation_scale`, `transition_animation_scale`, `animator_duration_scale` → 0.5 (immediate)
  - **Freeze cached apps (force)** — `cached_apps_freezer` → enabled (Android 11+, after a restart, asks you to type a confirmation word)
  - **Turn off Bluetooth always-on scanning** — `ble_scan_always_enabled` → 0 (immediate)
  - Needs `WRITE_SECURE_SETTINGS`, granted once with an adb command from a PC (copy button) or 'Allow with Shizuku' — can't be turned on without it
  - **Labs › Undo all** puts every changed setting back and turns all Labs features off. **Copy undo command** gives an adb command to undo from a PC even after uninstalling

## 1.3.0 — 2026-12-18
- 새 기능: **충전 기록** (배터리 탭) — 꽂은 순간부터 뽑을 때까지 충전마다 시작 → 끝 잔량 · 걸린 시간 · 속도(%/시간) · 최고 온도, 15% 넘게 충전한 기록으로 **추정 완충 용량(mAh)** 평균, 100%에 꽂혀 있던 시간
- 새 기능: **일별 요약** (배터리 탭) — 최근 7일 날짜별 화면 켜진 시간 · 쓴 배터리(%) · 충전한 양, 하루 평균 화면 시간
- 새 기능: **홈 화면 위젯** — 배터리 % · 화면 꺼짐 소모(%/시간) · 온도 · RAM · 저장 공간 여유. 설정에서 '홈 화면에 추가'
- 새 기능: **진단 보고서 공유** — 배터리 · 소모 속도 · 충전 · 많이 쓴 앱 · 점검 결과 · 메모리 · 저장 공간을 글로 묶어 메신저 · 메일로 (배터리 탭 '바로 가기' · 설정 › 정보)
- 🧪 **실험실** (설정, 모두 기본 꺼짐 · 불안정할 수 있음): 실시간 배터리 알림(상주 알림에 잔량 · 전류 · 온도 · 전압) · 충전 한도 알림(80 · 85 · 90 · 95%) · 발열 경고(42°C) · 화면 끄면 자동 메모리 정리(켤 때 한 번 더 확인). 하나라도 켜면 상주 알림과 함께 실행, 모두 끄면 멈춤
- 새 문구는 영어로도 (폰 언어가 한국어가 아니면 영어)

---

- New: **Charging history** (Battery tab) — every charge from plug-in to unplug: start → end level, duration, speed (%/h), max temperature, an **estimated full capacity (mAh)** averaged from charges over 15%, and time spent plugged in at 100%
- New: **Daily summary** (Battery tab) — screen-on time, battery used and charged for each of the last 7 days, plus average daily screen time
- New: **Home screen widget** — battery %, screen-off drain (%/h), temperature, RAM and free storage. Add it from Settings
- New: **Share diagnostic report** — battery, drain, charging, top apps, checkup findings, memory and storage as text you can send (Battery tab shortcuts · Settings › About)
- 🧪 **Labs** (Settings, all off by default, may be unstable): live battery notification (level, current, temperature, voltage) · charge limit alert (80/85/90/95%) · heat warning (42°C) · auto memory clean when the screen turns off (asks again before turning on). While any is on TaskNow runs with an ongoing notification; turn them all off and it stops
- New text is also in English (shown when the phone language isn't Korean)

## 1.2.0 — 2026-12-18
- 새 기능: **Shizuku 로 정밀 분석 허용** — PC 없이 폰 안에서. Shizuku 를 무선 디버깅으로 시작한 뒤 'Shizuku 로 허용'을 한 번 누르면 adb 명령과 같은 권한(DUMP · 사용 정보)이 열립니다 (앱별 배터리 mAh · 깨우기 · 삼성 기록 · 작업 관리자의 프로세스 · CPU · 메모리 · 온도). 허용은 앱을 지울 때까지 유지되어, 그다음엔 Shizuku 를 꺼도 됩니다.
- 버튼은 상황에 맞게 바뀝니다: Shizuku 받기 → Shizuku 열기(시작 안 됨) → Shizuku 로 허용

## 1.1.2 — 2026-12-18
- 고침: 보안 폴더 · 듀얼 앱을 쓰는 갤럭시에서 홈 · 배터리 화면을 열면 앱이 튕기던 문제 (다른 사용자 공간의 앱 이름을 물으면 Android 가 권한 오류를 냄). 이제 'YouTube (듀얼 앱)', '보안 폴더 앱 · UID …' 처럼 표시합니다.
- 고침: 앱별 데이터(Wi-Fi · 모바일) 사용량이 보안 폴더 · 듀얼 앱이 나오는 순간 집계를 멈춰 일부 앱이 빠지던 문제

## 1.1.1 — 2026-12-17
- 아무것도 안 해도 앱이 튕기던 문제 대응: 백그라운드 작업(15분 배터리 기록 · 화면 켜짐/꺼짐 · 충전기 기록 · 정밀 분석 · 배터리 점검)과 '작업' 탭 갱신이 실패해도 앱이 꺼지지 않게
- 설정에 '문제 기록' 추가: 앱이 튕기면 원인을 폰에 남기고 복사할 수 있게 (보내 주시면 원인 확인에 쓰여요)

## 1.1.0 — 2026-12-16
- 새 탭 '작업' — Windows 작업 관리자처럼
  - 프로세스: 앱별로 묶은 프로세스 (화면에 보이는 앱 · 백그라운드 · 캐시됨 · 시스템), 메모리 · CPU(읽을 수 있는 Android 에서), 정렬, 앱별 하위 프로세스 · PID · 상태, 끝내기 · 강제 중지 · 열기
  - 성능 (CPU-Z 처럼): 코어별 실시간 클럭 · 평균 클럭 그래프, GPU 사용률, 메모리 그래프, 온도(CPU · 표면 · 배터리 · 통신 칩) · 발열 상태, 배터리 전압 · 전류
  - 기기: SoC 이름 · 클러스터별 클럭, GPU 이름 · OpenGL, 화면(해상도 · dpi · 주사율 · HDR), 시스템(Android · 보안 패치 · 커널 · ABI · RAM · 저장 공간), 기능, 센서
- 정밀 분석 명령에 '사용 정보' 권한 추가 — Android 14 이후 일부 폰(갤럭시 · Android 17 등)은 DUMP 만으로는 dumpsys 가 거부됨. 거부되면 이유와 명령 복사 버튼을 보여 줌

## 1.0.0 — 2026-12-15
- 첫 버전: 배터리 진단 · 의심 앱 · 정밀 분석(adb DUMP, 삼성 기기 관리 기록) · 배터리 점검 · 앱 관리 · 저장 공간 정리 · 메모리
