package com.notipass.droid.model

enum class SummaryDeliveryType {
    NONE,               // 발송 안 함 (앱 내 보관 / 구글 드라이브 전용)
    LOCAL_NOTIFICATION, // 내 폰 상단바 알림만 띄우기
    SELF_SMS,           // 내 번호(나 자신)에게 문자로 발송
    TARGET_SMS,         // 지정된 다른 번호로 문자 발송
    TELEGRAM,           // 텔레그램 봇으로 발송 (아이폰/서브폰/PC 실시간 푸시)
    ALL                 // 상단바 알림 + 문자 + 텔레그램 모두 발송
}
