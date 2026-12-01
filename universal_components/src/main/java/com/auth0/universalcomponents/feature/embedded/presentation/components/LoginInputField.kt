package com.auth0.universalcomponents.feature.embedded.presentation.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import com.auth0.universalcomponents.presentation.ui.flow.flowSurface
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * A single-line text field for the identifier; takes focus when it first appears. [leading] sits before the text (the
 * country of a phone number) and [placeholder] shows while the field is empty.
 * The cursor starts at the end, so a pre-filled value (after Edit or Try again) is ready to edit. [trailing] sits after
 * the text (the eye of a hidden field), and [visualTransformation] draws what is typed as something else (dots).
 * [focusRequester] lets a screen take the focus back, as the password screen does after a rejection. Done keeps the
 * focus (and the keyboard) when [clearFocusOnDone] is false, for a field that is tried again at once. A field that is not
 * the last of a form takes [ImeAction.Next] as its [imeAction] and moves on in [onNext]; only one field of a form takes
 * the focus when it appears, so the others set [requestFocusOnAppear] to false. It grows with large text.
 */
@Composable
internal fun LoginInputField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isInvalid: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Email,
    placeholder: String? = null,
    leading: @Composable () -> Unit = {},
    trailing: @Composable () -> Unit = {},
    visualTransformation: VisualTransformation = VisualTransformation.None,
    onDone: () -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
    clearFocusOnDone: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onNext: () -> Unit = {},
    requestFocusOnAppear: Boolean = true,
) {
    val colors = Auth0Theme.colors
    val shape = Auth0Theme.shapes.medium
    val textColor = if (isInvalid) colors.textOnError else colors.textBold
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(Unit) { if (requestFocusOnAppear) focusRequester.requestFocus() }
    val focusManager = LocalFocusManager.current
    // A plain String field would start the cursor at 0; keeping the selection here lets it start at the end.
    var selection by remember { mutableStateOf(TextRange(value.length)) }
    var composition by remember { mutableStateOf<TextRange?>(null) }
    val fieldValue = TextFieldValue(
        text = value,
        selection = TextRange(selection.start.coerceAtMost(value.length), selection.end.coerceAtMost(value.length)),
        composition = composition,
    )

    BasicTextField(
        value = fieldValue,
        onValueChange = { changed ->
            selection = changed.selection
            composition = changed.composition
            if (changed.text != value) onValueChange(changed.text)
        },
        enabled = enabled,
        singleLine = true,
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        textStyle = Auth0Theme.typography.body.copy(color = textColor),
        cursorBrush = SolidColor(if (isInvalid) colors.textOnError else colors.textBold),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = keyboardType,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(
            onDone = {
                if (clearFocusOnDone) focusManager.clearFocus()
                onDone()
            },
            onNext = { onNext() },
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Auth0Theme.sizes.codeContainerHeight)
            .focusRequester(focusRequester)
            .flowSurface(shape, isFocused = isFocused, isError = isInvalid),
        decorationBox = { innerTextField ->
            Row(
                // No end padding on the row: the text keeps its own, so [trailing] (a 48 dp button) sits at the edge, as
                // the copy button of a recovery code does.
                modifier = Modifier.fillMaxWidth().padding(start = Auth0Theme.sizes.padding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading()
                Box(
                    modifier = Modifier.weight(1f).padding(end = Auth0Theme.sizes.padding),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && placeholder != null) {
                        // The regular text colour, a step lighter than what is typed. The
                        // disabled colour is a dark grey in dark mode, almost the field's own background.
                        Text(text = placeholder, style = Auth0Theme.typography.body, color = colors.textDefault)
                    }
                    innerTextField()
                }
                trailing()
            }
        },
    )
}
