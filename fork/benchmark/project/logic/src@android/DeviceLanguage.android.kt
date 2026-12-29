package recipes.logic

import android.content.res.Resources

actual fun deviceLanguage(): String = Resources.getSystem().configuration.locales[0].language
