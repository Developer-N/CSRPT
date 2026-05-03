package ir.namoo.religiousprayers.ui.settings.location

import android.Manifest
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditLocation
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.global.numeral
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import ir.namoo.religiousprayers.ui.settings.MyLocationSelector
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun ShowLocationDialog(
    closeDialog: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LocationSettingViewModel = koinViewModel(),
) {
    val context = LocalContext.current

    LaunchedEffect(context) {
        viewModel.loadData(context)
    }

    val locationPermissions = rememberMultiplePermissionsState(
        permissions = listOf(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ),
    )

    val isLoading by viewModel.isLoading.collectAsState()
    val cityName by viewModel.cityName.collectAsState()
    val latitude by viewModel.latitude.collectAsState()
    val longitude by viewModel.longitude.collectAsState()
    val provinceList by viewModel.provinceList.collectAsState()
    val selectedProvince by viewModel.selectedProvince.collectAsState()
    val cityList by viewModel.cityList.collectAsState()
    val selectedCity by viewModel.selectedCity.collectAsState()

    AlertDialog(
        modifier = modifier,
        onDismissRequest = closeDialog,
        icon = {
            Box(contentAlignment = Alignment.Center) {
                AnimatedVisibility(
                    visible = isLoading, enter = fadeIn(), exit = fadeOut(),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(5.dp),
                        strokeCap = StrokeCap.Round,
                        strokeWidth = 6.dp,
                    )
                }
                Icon(
                    imageVector = Icons.Default.EditLocation,
                    contentDescription = stringResource(id = R.string.location),
                )
            }
        },
        title = { Text(text = stringResource(id = R.string.select_city)) },
        dismissButton = {
            TextButton(
                modifier = Modifier.padding(horizontal = 5.dp),
                onClick = closeDialog,
            ) {
                Text(text = stringResource(id = R.string.cancel))
                Spacer(modifier = Modifier.padding(2.dp))
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(id = R.string.cancel),
                )
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.padding(horizontal = 5.dp),
                onClick = {
                    if (cityName.isNotEmpty()) {
                        viewModel.saveCityInfo(context, onSaved = closeDialog)
                    }
                },
                enabled = cityName.isNotEmpty() && !isLoading,
            ) {
                Text(text = stringResource(id = R.string.save_location))
                Spacer(modifier = Modifier.padding(2.dp))
                Icon(
                    imageVector = Icons.Default.Save,
                    contentDescription = stringResource(id = R.string.save_location),
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val pList = remember(provinceList) { provinceList.map { it.name } }
                val selectedProvinceName = selectedProvince?.name
                    ?: pList.firstOrNull()
                    ?: stringResource(id = R.string.select_city)

                MyLocationSelector(
                    locationList = pList,
                    selectedLocation = selectedProvinceName,
                    onSelectedLocationChange = { name ->
                        viewModel.updateSelectedProvince(provinceList.find { it.name == name })
                    },
                )

                val cList = remember(cityList) { cityList.map { it.name } }
                val selectedCityName = selectedCity?.name
                    ?: cList.firstOrNull()
                    ?: stringResource(id = R.string.select_city)

                MyLocationSelector(
                    locationList = cList,
                    selectedLocation = selectedCityName,
                    onSelectedLocationChange = { name ->
                        viewModel.updateSelectedCity(cityList.find { it.name == name })
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(2.dp))
                Text(text = stringResource(id = R.string.gps_location))
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ElevatedButton(
                        onClick = {
                            if (locationPermissions.allPermissionsGranted) {
                                viewModel.getCurrentLocation(context)
                            } else {
                                locationPermissions.launchMultiplePermissionRequest()
                            }
                        },
                    ) {
                        Text(text = stringResource(id = R.string.gps_location))
                        Spacer(modifier = Modifier.padding(4.dp))
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = stringResource(id = R.string.location),
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(2.dp))
                Text(text = stringResource(id = R.string.selected_location))
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = cityName,
                    label = {
                        Text(text = stringResource(id = R.string.city))
                    },
                    onValueChange = { viewModel.updateCityInfo(it, latitude, longitude) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    supportingText = {
                        Column {
                            Row {
                                Text(text = "${stringResource(id = R.string.longitude)}: ")
                                AnimatedContent(targetState = longitude, label = "longitude") {
                                    Text(
                                        text = numeral.format(it),
                                    )
                                }
                            }
                            Row {
                                Text(text = "${stringResource(id = R.string.latitude)}: ")
                                AnimatedContent(targetState = latitude, label = "latitude") {
                                    Text(text = numeral.format(it))
                                }
                            }
                        }
                    },
                    enabled = !isLoading,
                    isError = cityName.isEmpty(),
                )

            }
        },
    )
}

@Preview
@Composable
private fun PreviewLocationDialog() {
    ShowLocationDialog(closeDialog = {})
}
