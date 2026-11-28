package com.notipass.droid.model

enum class ActionType {
    WEBHOOK,    // HTTP Webhook 전송
    SMS,        // SMS 문자 발송
    TELEGRAM,   // 텔레그램 봇 전송 (0원 무료 푸시)
    BOTH,       // 웹훅 및 SMS 동시 실행
    ALL         // 웹훅, SMS, 텔레그램 모두 실행
}
