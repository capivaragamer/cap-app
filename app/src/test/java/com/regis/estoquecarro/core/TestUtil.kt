package com.regis.estoquecarro.core

inline fun <reified T : Throwable> expectThrows(block: () -> Unit): T {
    try {
        block()
    } catch (e: Throwable) {
        if (e is T) return e
        throw AssertionError("Esperava ${T::class.simpleName} mas veio ${e::class.simpleName}: ${e.message}")
    }
    throw AssertionError("Esperava ${T::class.simpleName}, mas nada foi lançado")
}
