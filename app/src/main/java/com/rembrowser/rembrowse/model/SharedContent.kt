package com.rembrowser.rembrowse.model

/** Something handed to another app through Android's share sheet: an address, or words of a page's own. */
data class SharedContent(val text: String, val title: String? = null) {

    companion object {
        /**
         * What a page shares can be any length, and an app that hands another one more than about a
         * megabyte is ended by Android. Far more than any message or post holds.
         */
        const val MAX_TEXT = 50_000
        const val MAX_TITLE = 500

        /** A page or a link, by its address. */
        fun ofAddress(url: String, title: String? = null): SharedContent = of(title, null, url)

        /** What a page's own Share button hands over: the address after the words, as Chrome puts them. */
        fun of(request: PagePrompt.Share): SharedContent = of(request.title, request.text, request.url)

        private fun of(title: String?, text: String?, url: String?): SharedContent {
            val name = title?.trim()?.take(MAX_TITLE)?.takeIf { it.isNotEmpty() }
            val address = url?.takeIf { it.isNotBlank() }
            // The address is what matters, so it is the words that give way
            val words = text?.takeIf { it.isNotBlank() }?.take((MAX_TEXT - (address?.length ?: 0)).coerceAtLeast(0))
            val body = listOfNotNull(words, address).filter { it.isNotEmpty() }.joinToString(" ").take(MAX_TEXT)
            return SharedContent(text = body.ifEmpty { name.orEmpty() }, title = name)
        }
    }
}
