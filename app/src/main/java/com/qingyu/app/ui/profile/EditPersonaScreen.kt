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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qingyu.app.domain.model.Gender
import com.qingyu.app.domain.model.UserPersona
import com.qingyu.app.ui.components.PrimaryWarmButton
import com.qingyu.app.ui.theme.CoralPeach
import com.qingyu.app.ui.theme.WarmCream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditPersonaScreen(
    persona: UserPersona,
    onSave: (UserPersona) -> Unit,
    onBack: () -> Unit
) {
    var nickname by remember { mutableStateOf(persona.nickname) }
    var age by remember { mutableStateOf(persona.age.toString()) }
    var gender by remember {
        mutableStateOf(
            when (persona.gender) {
                Gender.MALE, Gender.FEMALE, Gender.OTHER -> persona.gender
                else -> Gender.OTHER
            }
        )
    }
    var city by remember { mutableStateOf(persona.city) }
    var interests by remember { mutableStateOf(persona.interests.joinToString("、")) }
    var style by remember { mutableStateOf(persona.communicationStyle) }
    var lookingFor by remember { mutableStateOf(persona.lookingFor) }
    var bio by remember { mutableStateOf(persona.bio) }

    Scaffold(
        containerColor = WarmCream,
        topBar = {
            TopAppBar(
                title = { Text("编辑同频名片") },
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Field("昵称", nickname) { nickname = it }
            Field("年龄", age) { age = it.filter(Char::isDigit).take(2) }
            Text("性别", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Gender.FEMALE, Gender.MALE, Gender.OTHER).forEach { option ->
                    FilterChip(
                        selected = gender == option,
                        onClick = { gender = option },
                        label = { Text(option.label) }
                    )
                }
            }
            Field("城市", city) { city = it }
            Field("兴趣（顿号分隔）", interests) { interests = it }
            Field("沟通风格", style) { style = it }
            Field("希望遇见", lookingFor) { lookingFor = it }
            Field("简介", bio, singleLine = false) { bio = it }
            Spacer(Modifier.height(8.dp))
            PrimaryWarmButton("保存") {
                val interestList = interests.split("、", ",", "，").map { it.trim() }.filter { it.isNotBlank() }
                onSave(
                    persona.copy(
                        nickname = nickname.ifBlank { persona.nickname },
                        age = age.toIntOrNull() ?: persona.age,
                        gender = gender,
                        city = city.trim(),
                        interests = interestList,
                        communicationStyle = style.trim(),
                        lookingFor = lookingFor.trim(),
                        bio = bio.trim(),
                        tags = interestList.take(6),
                        onboardingCompleted = true
                    )
                )
            }
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    singleLine: Boolean = true,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CoralPeach,
            cursorColor = CoralPeach,
            focusedLabelColor = CoralPeach
        )
    )
}
