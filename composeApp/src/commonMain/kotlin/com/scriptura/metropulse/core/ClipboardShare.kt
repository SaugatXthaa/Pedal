package com.scriptura.metropulse.core

/* Platform clipboard + share sheet — used by the Bible verse actions. */

/** Copies [text] to the system clipboard (best effort, no return value). */
expect fun copyToClipboard(text: String)

/** Opens the platform share sheet with [text] (Android Intent / iOS activity view). */
expect fun shareText(text: String)
