# 배터리 설계 용량 (숨은 API, 실패하면 무시)
-dontwarn com.android.internal.**

# Shizuku: newProcess 를 리플렉션으로 부름 (ShizukuGrant.exec) — 지우거나 이름을 바꾸지 않게
-keep class rikka.shizuku.Shizuku { *; }
-keep class rikka.shizuku.ShizukuRemoteProcess { *; }
