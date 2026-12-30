package com.qingyu.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qingyu.app.domain.model.Gender
import com.qingyu.app.domain.model.PreferenceFilters
import com.qingyu.app.ui.components.PrimaryWarmButton
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.WarmCream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FiltersScreen(
    filters: PreferenceFilters,
    onSave: (PreferenceFilters) -> Unit,
    onBack: () -> Unit
) {
    var city by remember { mutableStateOf(filters.city) }
    var sameCity by remember { mutableStateOf(filters.sameCityPreferred) }
    var ageMin by remember { mutableIntStateOf(filters.ageMin) }
    var ageMax by remember { mutableIntStateOf(filters.ageMax) }
    var genderPref by remember { mutableStateOf(filters.genderPreference) }

    Scaffold(
        containerColor = WarmCream,
        topBar = {
            TopAppBar(
                title = { Text("硬性偏好筛选") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = WarmCream)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = city,
                onValueChange = { city = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("城市") },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CoralPeach,
                    cursorColor = CoralPeach
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("同城优先", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "开启后同城好友排序更靠前",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = sameCity,
                    onCheckedChange = { sameCity = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = CoralPeach)
                )
            }

            Text("年龄范围：$ageMin – $ageMax", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(18 to 28, 22 to 35, 25 to 40, 18 to 45).forEach { (min, max) ->
                    FilterChip(
                        selected = ageMin == min && ageMax == max,
                        onClick = {
                            ageMin = min
                            ageMax = max
                        },
                        label = { Text("$min-$max") }
                    )
                }
            }

            Text("性别偏好", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Gender.ANY, Gender.FEMALE, Gender.MALE, Gender.OTHER).forEach { g ->
                    FilterChip(
                        selected = genderPref == g,
                        onClick = { genderPref = g },
                        label = { Text(g.label) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            PrimaryWarmButton("保存筛选") {
                onSave(
                    PreferenceFilters(
                        city = city.trim(),
                        sameCityPreferred = sameCity,
                        ageMin = ageMin,
                        ageMax = ageMax,
                        genderPreference = genderPref
                    )
                )
            }
        }
    }
}
