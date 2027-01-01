fun greeting(): String =
    checkNotNull(object {}.javaClass.getResource("/greeting.txt")) { "greeting.txt is missing" }.readText()
