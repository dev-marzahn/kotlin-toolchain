package recipes.logic

actual fun deviceLanguage(): String = System.getProperty("user.language")
