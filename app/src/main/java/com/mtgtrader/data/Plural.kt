package com.mtgtrader.data

/** "1 card", "5 cards". Since 1.147. */
fun plural(n: Int, word: String): String = "$n $word" + if (n == 1) "" else "s"
