package io.asqio.sdk.image

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 送る前の、選んだ画像 */
internal data class ImageDraft(
    val images: List<OutgoingImage> = emptyList(),
    val isLoading: Boolean = false,
    /** 選んだ画像を足せなかったときに、画面に出す文 */
    val error: String? = null,
) {
    val isEmpty: Boolean get() = images.isEmpty() && !isLoading
    val remainingCount: Int get() = OutgoingImage.MAX_COUNT - images.size
    val canAdd: Boolean get() = remainingCount > 0 && !isLoading
}

/** [ImageDraft] を持ち、選ばれた画像を読み込みます。画面を離れても残るよう、ViewModel に置きます */
internal class ImageDraftHolder(private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(ImageDraft())
    val state: StateFlow<ImageDraft> = _state.asStateFlow()

    private var loading: Job? = null

    /** [sources] を 1 つずつ [load] で読み、読めたものから足します */
    fun <T> add(sources: List<T>, load: suspend (T) -> OutgoingImage?) {
        if (sources.isEmpty() || !_state.value.canAdd) return

        // 古い端末の選択画面は、選べる枚数を制限しない
        val accepted = sources.take(_state.value.remainingCount)
        _state.update { it.copy(isLoading = true, error = null) }
        loading = scope.launch {
            var error = if (accepted.size < sources.size) "画像は ${OutgoingImage.MAX_COUNT} 枚まで送れます" else null
            for (source in accepted) {
                val image = load(source)
                if (image != null) {
                    _state.update { it.copy(images = it.images + image) }
                } else {
                    error = "読み込めない画像がありました"
                }
            }
            _state.update { it.copy(isLoading = false, error = error) }
        }
    }

    /** クラウドにある写真は、読み込みに長くかかることがある。待たずに取りやめられるようにする */
    fun cancelLoading() {
        loading?.cancel()
        _state.update { it.copy(isLoading = false) }
    }

    fun remove(image: OutgoingImage) {
        _state.update { it.copy(images = it.images - image) }
    }

    fun showError(message: String) {
        _state.update { it.copy(error = message) }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    fun clear() {
        loading?.cancel()
        _state.value = ImageDraft()
    }
}
