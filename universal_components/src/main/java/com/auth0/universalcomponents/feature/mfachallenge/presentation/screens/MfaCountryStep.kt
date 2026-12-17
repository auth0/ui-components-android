package com.auth0.universalcomponents.feature.mfachallenge.presentation.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.sp
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInputField
import com.auth0.universalcomponents.presentation.ui.components.sheet.Auth0BottomSheetScope
import com.auth0.universalcomponents.presentation.ui.components.sheet.sheetDividerColor
import com.auth0.universalcomponents.presentation.ui.mfa.phone.Country
import com.auth0.universalcomponents.theme.Auth0Theme
import com.auth0.universalcomponents.theme.HAIRLINE

/**
 * The list of countries to take the dial code from, as a step of the sheet in place of the number: the title and the search
 * field sit where the other steps have theirs, and a tap on a country calls [onSelect]. The close button of the sheet,
 * which the caller turns into a way back, goes with it. The search never opens the keyboard by itself.
 */
@Composable
internal fun Auth0BottomSheetScope.CountryStep(onSelect: (Country) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val countries = remember(query) { Country.countries.sortedBy { it.name }.matching(query) }
    Header(title = stringResource(R.string.select_country_code))
    Column(verticalArrangement = Arrangement.spacedBy(Auth0Theme.dimensions.spacingSm)) {
        LoginInputField(
            value = query,
            onValueChange = { query = it },
            keyboardType = KeyboardType.Text,
            placeholder = stringResource(R.string.search_country),
            trailing = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = stringResource(R.string.search),
                    tint = Auth0Theme.colors.textDefault,
                    modifier = Modifier
                        .padding(end = Auth0Theme.sizes.padding)
                        .size(Auth0Theme.sizes.iconMedium),
                )
            },
            requestFocusOnAppear = false,
        )
        Column {
            countries.forEachIndexed { index, country ->
                if (index > 0) HorizontalDivider(thickness = HAIRLINE, color = sheetDividerColor())
                CountryRow(country) { onSelect(country) }
            }
        }
    }
}

/** The countries whose name or dial code begins with [query], all of them when it is empty. */
internal fun List<Country>.matching(query: String): List<Country> =
    if (query.isEmpty()) {
        this
    } else {
        filter { it.name.startsWith(query, ignoreCase = true) || it.phoneCode.startsWith(query) }
    }

@Composable
private fun CountryRow(country: Country, onClick: () -> Unit) {
    val dimensions = Auth0Theme.dimensions
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = dimensions.spacingSm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimensions.spacingMd),
    ) {
        Text(text = country.flagEmoji, fontSize = 20.sp)
        Text(
            text = "${country.name} (${country.phoneCode})",
            style = Auth0Theme.typography.body,
            color = Auth0Theme.colors.textBold,
        )
    }
}
