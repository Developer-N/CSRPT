@file:Suppress("ModifierParameter")

package ir.namoo.religiousprayers.ui.intro

import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.global.numeral
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.MultiplePermissionsState
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import ir.namoo.religiousprayers.ui.settings.MyLocationSelector
import ir.namoo.religiousprayers.ui.shared.LoadingUIElement
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun IntroCustomLocationScreen(
    startMainActivity: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: IntroCustomLocationViewModel = koinViewModel(),
) {
    val locationPermissions = rememberMultiplePermissionsState(
        permissions = listOf(
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
        ),
    )
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.loadData()
    }

    LaunchedEffect(key1 = locationPermissions.allPermissionsGranted) {
        if (locationPermissions.allPermissionsGranted) {
            viewModel.getCurrentLocation(context)
        }
    }
    ElevatedCard(
        modifier = modifier
            .padding(8.dp)
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring()),
    ) {
        AnimatedContent(
            targetState = locationPermissions.allPermissionsGranted, label = "location",
        ) { areGranted ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(
                    visible = uiState.isLoading,
                    enter = slideInVertically(),
                    exit = shrinkVertically(),
                ) {
                    LoadingUIElement()
                }
                AnimatedVisibility(
                    visible = uiState.message.isNotEmpty(),
                    enter = slideInVertically(),
                    exit = shrinkVertically(),
                ) {
                    Text(
                        modifier = Modifier
                            .padding(8.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(8.dp),
                        text = uiState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        textAlign = TextAlign.Center,
                        fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                AnimatedVisibility(
                    visible = areGranted && !uiState.isLoading,
                    enter = slideInVertically(),
                    exit = shrinkVertically(),
                ) {
                    ShowLocationSection(
                        viewModel = viewModel,
                        uiState = uiState,
                        startMainActivity = startMainActivity,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                AnimatedVisibility(
                    visible = !areGranted && !uiState.isLoading,
                    enter = slideInVertically(),
                    exit = shrinkVertically(),
                ) {
                    GetPermissionSection(locationPermissions = locationPermissions)
                }
            }
        }
    }

}//end of IntroCustomLocationScreen

@OptIn(ExperimentalPermissionsApi::class)
@Composable
@SuppressLint("ModifierParameter")
fun GetPermissionSection(
    locationPermissions: MultiplePermissionsState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            modifier = Modifier.padding(8.dp),
            text = stringResource(id = R.string.first_setup_location_message),
            fontSize = MaterialTheme.typography.bodyMedium.fontSize,
            fontWeight = FontWeight.SemiBold,
        )
        Button(
            modifier = Modifier.padding(8.dp),
            onClick = { locationPermissions.launchMultiplePermissionRequest() },
        ) {
            Text(
                text = stringResource(id = R.string.ok),
                fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
@SuppressLint("ModifierParameter")
fun ShowLocationSection(
    viewModel: IntroCustomLocationViewModel,
    uiState: IntroCustomLocationUiState,
    startMainActivity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val provinceNames = remember(uiState.provinceList) { uiState.provinceList.map { it.name } }
    val cityNames = remember(uiState.cityList) { uiState.cityList.map { it.name } }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TextField(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            value = uiState.city,
            onValueChange = { viewModel.updateCity(it) },
            label = {
                Text(
                    stringResource(id = R.string.city),
                )
            },
            isError = uiState.city.isEmpty(),
            maxLines = 1,
            enabled = !uiState.isLoading,
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            supportingText = {
                AnimatedVisibility(
                    visible = uiState.city.isEmpty(),
                    enter = slideInVertically(),
                    exit = shrinkVertically(),
                ) {
                    Text(
                        text = stringResource(id = R.string.enter_city_name),
                        fontSize = MaterialTheme.typography.bodySmall.fontSize,
                    )
                }
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            Text(
                modifier = Modifier.padding(4.dp),
                text = numeral.format("${stringResource(id = R.string.latitude)} = ${uiState.latitude}"),
                fontSize = MaterialTheme.typography.bodySmall.fontSize,
                fontWeight = FontWeight.SemiBold,
                color = if (uiState.latitude.isEmpty()) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
            )

            Text(
                modifier = Modifier.padding(4.dp),
                text = numeral.format(" ${stringResource(id = R.string.longitude)} = ${uiState.longitude} "),
                fontSize = MaterialTheme.typography.bodySmall.fontSize,
                fontWeight = FontWeight.SemiBold,
                color = if (uiState.longitude.isEmpty()) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
            )

        }
        AnimatedVisibility(visible = !uiState.isLoading && uiState.provinceList.isNotEmpty() && uiState.cityList.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(modifier = Modifier.padding(8.dp))

                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    text = stringResource(id = R.string.select_location_if_not_detect),
                    fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                ) {
                    MyLocationSelector(
                        locationList = provinceNames,
                        selectedLocation = uiState.selectedProvince?.name ?: "",
                        onSelectedLocationChange = { name ->
                            viewModel.updateSelectedProvince(uiState.provinceList.find { it.name == name })
                        },
                    )

                    MyLocationSelector(
                        locationList = cityNames,
                        selectedLocation = uiState.selectedCity?.name ?: "",
                        onSelectedLocationChange = { name ->
                            viewModel.updateSelectedCity(uiState.cityList.find { it.name == name })
                        },
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(8.dp))
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            Button(enabled = !uiState.isLoading, onClick = { viewModel.getCurrentLocation(context) }) {
                Text(text = stringResource(id = R.string.renew_location))
                Icon(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    imageVector = Icons.Filled.Autorenew,
                    contentDescription = stringResource(id = R.string.location),
                )
            }
            Button(
                enabled = !uiState.isLoading && uiState.city.isNotEmpty() && uiState.latitude.isNotEmpty() && uiState.longitude.isNotEmpty(),
                onClick = {
                    viewModel.saveAndContinue(
                        context, startMainActivity,
                    )
                },
            ) {
                Text(text = stringResource(id = R.string.save_location))
                Icon(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    imageVector = Icons.Filled.Save,
                    contentDescription = stringResource(id = R.string.location),
                )
            }
        }
    }
}


