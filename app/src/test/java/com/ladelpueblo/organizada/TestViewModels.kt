package com.ladelpueblo.organizada

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

/** Before closing the database: reading a closed one fails later, in the middle of another test. */
fun List<ViewModel>.stop() = runBlocking { forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
