// TaskNow 부팅 애니메이션 장면 (NowKit/Boot/gen_boot.py 가 만든 파일. 고치려면 거기서)
package com.namulabs.tasknow

internal object BootScene {
    const val LIGHT = 0xFF2FD3E6.toInt()
    const val DARK = 0xFF0590B0.toInt()
    const val MS = 980f
    val PARTS = arrayOf(
        "S|M47,36h14a7,7 0 0,1 7,7v27a7,7 0 0,1 -7,7h-14a7,7 0 0,1 -7,-7v-27a7,7 0 0,1 7,-7z|tr 80 460 0 1 io",
        "S|M49,29.5h10|y 380 540 -12 0 b;a 380 460 0 1",
        "F|M50,58.5h8a3,3 0 0,1 3,3v5.5a3,3 0 0,1 -3,3h-8a3,3 0 0,1 -3,-3v-5.5a3,3 0 0,1 3,-3z|p 54 70;sy 440 700 0 2.1 io;sy 720 900 1 0.4762 io",
        "W|700",
    )
}
