package app.farvater.vpn.data

import android.content.Context
import androidx.annotation.StringRes
import java.io.IOException
import java.net.UnknownHostException

interface LocalizedError {
    val textId: Int
    val arguments: Array<out Any>
}

class LocalizedIOException(
    @param:StringRes override val textId: Int,
    override vararg val arguments: Any,
) : IOException("Zefy error $textId"), LocalizedError

class LocalizedHostException(
    @param:StringRes override val textId: Int,
    override vararg val arguments: Any,
) : UnknownHostException("Zefy DNS error $textId"), LocalizedError

class LocalizedStateException(
    @param:StringRes override val textId: Int,
    override vararg val arguments: Any,
) : IllegalStateException("Zefy state error $textId"), LocalizedError

fun Throwable.userMessage(context: Context): String = if (this is LocalizedError) {
    context.localizedString(textId, *arguments)
} else {
    message ?: javaClass.simpleName
}
