package com.example.voiceflow.domain.text

/** Placeholder texts that messengers draw themselves and report as if the user had typed them. */
object Placeholders {

    private val KNOWN = listOf(
        // Russian / Ukrainian
        "Сообщение", "Написать", "Написать сообщение", "Напишите сообщение", "Введите сообщение",
        "Введите текст", "Введите текст сообщения", "Ваше сообщение", "Новое сообщение", "Текст сообщения",
        "Комментарий", "Написать комментарий", "Добавить комментарий", "Добавьте комментарий", "Добавить подпись",
        "Добавьте подпись", "Подпись", "Ответить", "Написать ответ", "Поиск", "Начните вводить",
        "Анонимное сообщение", "Сообщение без звука", "Повідомлення", "Написати повідомлення", "Введіть повідомлення",
        // English
        "Message", "Messages", "Type a message", "Type message", "Type your message", "Write a message",
        "Write message", "Enter message", "Enter a message", "Enter text", "Enter your message", "Send a message",
        "Send message", "New message", "Text message", "Chat message", "RCS message", "SMS message", "Signal message",
        "Your message", "Type here", "Type something", "Start typing", "Write something", "Write here", "Aa",
        "Comment", "Add a comment", "Write a comment", "Add comment", "Add a caption", "Caption", "Reply",
        "Write a reply", "Broadcast", "Silent broadcast", "Anonymous message", "Send anonymously", "Search",
        // Other common languages
        "Nachricht", "Nachricht schreiben", "Mensaje", "Escribe un mensaje", "Mensagem", "Messaggio",
        "Scrivi un messaggio", "Écrire un message", "Wiadomość", "Mesaj",
    ).map(::normalize).toSet()

    /** Lowercase, without invisible characters, surrounding whitespace or a trailing ellipsis/colon. */
    fun normalize(text: CharSequence): String = text.toString()
        .filterNot { it.code in 0x200B..0x200F || it.code == 0x2060 || it.code == 0xFEFF } // zero-width marks
        .replace(0xA0.toChar(), ' ') // no-break space
        .trim()
        .trimEnd('.', '…', ':', ' ')
        .lowercase()

    fun isKnown(text: CharSequence): Boolean = normalize(text) in KNOWN
}
