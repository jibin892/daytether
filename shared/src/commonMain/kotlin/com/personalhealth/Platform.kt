package com.personalhealth

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform