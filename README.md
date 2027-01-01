# TapCare

(옛 이름: TaskNow · formerly TaskNow)

**휴대폰 관리** — 배터리를 누가 먹는지, 어떤 앱 · 파일이 무거운지, 메모리는 어떤지 한 앱에서.
**Phone manager for Android** — what drains your battery, which apps and files take up space, and how your memory is doing.

**[🌐 웹사이트 · Website](https://kgy9948.github.io/TapCare/)** · [다운로드 · Download](../../releases/latest)

## 기능
- **작업 관리자 (Windows 처럼)**: 앱별 프로세스 · 메모리 · CPU · 상태, 끝내기 · 강제 중지 — 정밀 분석 권한 필요
- **성능 · 기기 정보 (CPU-Z 처럼)**: 코어별 실시간 클럭, GPU 사용률, 온도, SoC · GPU · 화면 · 시스템 · 센서
- **배터리 진단**: 15분마다 잔량 기록 · 그래프, 화면 켜짐/꺼짐 시간당 소모(%/h)와 정상 여부, 온도 · 전류 · 전압 · 추정 완충 용량 · 충전 횟수
- **배터리 의심 앱**: 화면 꺼진 동안 실행 시간 · 백그라운드 데이터 · '배터리 제한 없음' · 항상 위치 허용으로 점수 (24시간 · 3일 · 7일), 화면에서 오래 쓴 앱
- **어젯밤**: 자는 동안 쓴 배터리, 평소 밤과 비교, 밤새 돌던 앱 (그 밤에만 오래 돈 앱이 먼저)
- **바꾸기 전과 후**: 앱 설치 · 업데이트 · 내가 적은 변화 앞뒤의 소모를 내 기록으로 비교
- **충전 버릇** · 남은 시간 어림 · 배터리 기록 CSV 저장
- **정밀 분석 (PC 연결 한 번)**: `adb shell "pm grant com.namulabs.tasknow android.permission.DUMP; pm grant com.namulabs.tasknow android.permission.PACKAGE_USAGE_STATS"` → 앱별 실제 배터리 mAh, 부품별 소모, 깨우기(wakelock), 블루투스 검색 시간, 삼성 폰은 기기 관리 일별 소모 · 이상 앱 · 배터리 수명(%), 앱별 메모리 · CPU
- **배터리 점검**: 밝기 · 화면 꺼짐 시간 · 주사율 · AOD · 블루투스/Wi-Fi 검색 항상 켜짐 · 삼성 근처 기기 검색 · 핫스팟 · 신호 · 절전 · 적응형 배터리 · 제한 없음 앱 — 문제마다 설정 화면 바로 열기
- **앱 관리**: 크기(앱 · 데이터 · 캐시) · 최근 7일 사용 · 마지막 사용 · 30일 데이터 · 설치일 정렬, 안 쓰는 앱 골라 삭제, 백그라운드 끝내기, APK 저장, 권한 · 특별 접근 점검
- **저장 공간**: 종류별 사용량, 정리(빈 폴더 · 썸네일 캐시 · 임시/로그 · APK · 오래된 받은 파일 · 오래된 큰 파일 · 스크린샷/화면 녹화), 큰 파일, 중복(크기 → 앞뒤 64KB → MD5), 폴더 지도, 30일 휴지통 · 지우기 전에 열어 보기 · 중복은 마지막 한 벌을 항상 남김
- **메모리**: 실시간 RAM 그래프, 여유 · 캐시 · 활성 · 스왑 구성, 메모리 정리(홈 · 키보드 · 접근성 · 알림 읽기 앱 제외, Android 14 이상은 Shizuku 필요)
- **충전 기록 · 일별 요약**: 충전마다 잔량 · 시간 · 속도 · 최고 온도 · 추정 완충 용량, 최근 7일 화면 시간 · 쓴 배터리 · 충전량
- **홈 화면 위젯** (배터리 · 화면 꺼짐 소모 · 온도 · RAM · 저장 공간 여유) · **진단 보고서 공유** (글)
- **처음 설정** (첫 실행 때 · 설정 › '처음 설정 다시'): 모양(테마 · 언어) → 권한(사용 정보 · 정밀 분석 Shizuku/adb · 모든 파일 · 알림, 각각 이유 설명) → 핵심 옵션 → 실험실 → 요약. 모든 단계 건너뛰기 가능
- **🧪 실험실** (기본 꺼짐): 실시간 배터리 알림 · 충전 한도 알림 · 발열 경고 · 화면 끄면 자동 메모리 정리 · 화면 켜면 대기 소모 알림 · 그때까지 버틸까 (정한 시각의 잔량 어림)
  - **시스템 튜닝** (Android 설정을 바꿈 · adb/Shizuku 로 `WRITE_SECURE_SETTINGS` 허용 필요 · 켤 때 경고 · 원래 값 백업 · '모두 되돌리기'): 애니메이션 0.5배 · 캐시된 앱 일시 정지(강제) · 블루투스 항상 검색 끄기
- 인터넷 권한 없음 (모든 분석은 폰 안에서) · 심플 라이트 / 심플 다크 / 자동
- 설정 › 정보: 버그 리포트 · 이메일 · X · 후원

## 권한
| 권한 | 쓰는 곳 |
|---|---|
| 사용 정보 접근 | 앱별 사용 시간 · 포그라운드 서비스 · 데이터 · 앱 크기 |
| 모든 파일 접근 | 큰 파일 · 중복 · 폴더 지도 · 정리 |
| 백그라운드 프로세스 종료 | 메모리 정리 (Android 13 까지) |
| DUMP (선택, adb) | 정밀 분석 (dumpsys batterystats · sdhms · meminfo · cpuinfo) |

## 앱 성격
| 항목 | TapCare |
|---|---|
| 관리자 권한 | X |
| 자동 실행 | X (배터리 기록만 15분마다) |
| NowDock 실행 · 관리 · 업데이트 | X (Android) |
| 앱 자체 자동 업데이트 | X |
| 추가 테마 · 클로드 에디션 | X · X |
| CLI | X |

## 빌드
Android SDK 35 · JDK 17+: `cd android && gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.
배포 서명 키는 `android/signing/` (저장소에 없음 — 잃어버리면 같은 앱으로 업데이트할 수 없음).

## English
TapCare logs your battery every 15 minutes and works out screen-on and screen-off drain per hour, ranks apps that run or use data in the background, and shows what happened last night, compares the drain before and after an app update, reads your charging habits, and checks settings that cost battery (brightness, refresh rate, always-on scanning, hotspot, signal…). Grant the DUMP permission once over adb to see real per-app mAh, wakelocks and, on Samsung phones, the Device Care daily history and flagged apps. It also lists every app by size, usage and data, cleans storage (junk, large files, duplicates, folder map, 30-day trash) and shows and frees memory (Android 14 and later need Shizuku for that). No internet permission. Android 8.0+.

MIT License · NAMU.LABS
