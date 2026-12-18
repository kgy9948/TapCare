# Changelog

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
