package com.thoughts.app.domain.index

/** Requests a finite local recovery pass, never a download. */
fun interface IndexRecovery {
  fun request()
}
