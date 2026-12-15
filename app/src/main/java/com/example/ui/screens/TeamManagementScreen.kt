package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.MemberIdentityUtils
import com.example.data.TeamMember
import com.example.data.UserRole
import com.example.ui.theme.LocalBSquareColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamManagementScreen(
    firmName: String,
    ownerContactLabel: String,
    teamMembers: List<TeamMember>,
    currentRole: UserRole,
    isBusy: Boolean,
    onBack: () -> Unit,
    onSaveMember: (
        displayName: String,
        email: String,
        phone: String,
        role: UserRole,
        active: Boolean,
        existingMemberKey: String?
    ) -> Unit,
    onRemoveMember: (TeamMember) -> Unit
) {
    BackHandler(onBack = onBack)

    val semantic = LocalBSquareColors.current
    var showEditorDialog by remember { mutableStateOf(false) }
    var editingMember by remember { mutableStateOf<TeamMember?>(null) }
    var pendingDeleteMember by remember { mutableStateOf<TeamMember?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Team & Access Control",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = firmName.ifBlank { "B Square and Associates" },
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.gold
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("team_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            if (currentRole.canManageTeam) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingMember = null
                        showEditorDialog = true
                    },
                    icon = { Icon(Icons.Filled.GroupAdd, contentDescription = "Add User") },
                    text = { Text("Add User") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("team_add_member_fab")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Governance Info Banner
                item(key = "team_intro") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = semantic.goldContainer.copy(alpha = 0.7f)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AdminPanelSettings,
                                contentDescription = null,
                                tint = semantic.heroBanner,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Multi-User Role Access Control",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = semantic.heroBanner,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (currentRole.canManageTeam) {
                                        "Add accountants, managers, staff, or co-admins by their Google email or mobile OTP number. When they sign in, this workspace appears automatically under their assigned role."
                                    } else {
                                        "You are viewing the workspace team directory as ${currentRole.label}. Only Admins can add users or change roles."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.heroBanner
                                )
                            }
                        }
                    }
                }

                // Workspace Owner Card
                item(key = "owner_card") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, semantic.gold.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(semantic.heroBanner),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = semantic.gold,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Workspace Owner",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = ownerContactLabel.ifBlank { "Primary Firm Account" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            RoleBadge(role = UserRole.ADMIN)
                        }
                    }
                }

                // Team Members List Header
                item(key = "members_header") {
                    Text(
                        text = "ASSIGNED TEAM MEMBERS (${teamMembers.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.gold,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (teamMembers.isEmpty()) {
                    item(key = "no_members_card") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "No team members added yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Tap Add User to invite an Accountant, Manager, Staff member, or additional Admin.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(teamMembers, key = { it.memberKey }) { member ->
                        TeamMemberCard(
                            member = member,
                            canManage = currentRole.canManageTeam,
                            isBusy = isBusy,
                            onToggleActive = { active ->
                                onSaveMember(
                                    member.displayName,
                                    member.email,
                                    member.phone,
                                    member.parsedRole,
                                    active,
                                    member.memberKey
                                )
                            },
                            onEdit = {
                                editingMember = member
                                showEditorDialog = true
                            },
                            onDelete = { pendingDeleteMember = member }
                        )
                    }
                }

                // Role Permissions Matrix Reference
                item(key = "permissions_matrix") {
                    RolePermissionsReferenceCard()
                }

                item(key = "team_bottom_spacer") {
                    Spacer(modifier = Modifier.height(76.dp))
                }
            }
        }
    }

    if (showEditorDialog) {
        TeamMemberEditorDialog(
            initialMember = editingMember,
            isBusy = isBusy,
            onDismiss = {
                showEditorDialog = false
                editingMember = null
            },
            onSave = { name, email, phone, role, active, existingKey ->
                onSaveMember(name, email, phone, role, active, existingKey)
                showEditorDialog = false
                editingMember = null
            }
        )
    }

    val deleteTarget = pendingDeleteMember
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteMember = null },
            title = { Text("Revoke User Access?") },
            text = {
                Text("Remove ${deleteTarget.displayName} (${deleteTarget.memberKey}) from $firmName? They will immediately lose access to this workspace.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveMember(deleteTarget)
                        pendingDeleteMember = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remove User")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteMember = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun TeamMemberCard(
    member: TeamMember,
    canManage: Boolean,
    isBusy: Boolean,
    onToggleActive: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isPhoneLogin = member.memberKey.startsWith("+")
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("team_member_card_${member.memberKey}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (member.active) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            }
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPhoneLogin) Icons.Filled.PhoneAndroid else Icons.Filled.Email,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = member.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = member.memberKey,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                RoleBadge(role = member.parsedRole)
            }

            Text(
                text = member.parsedRole.summary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (canManage) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Switch(
                            checked = member.active,
                            onCheckedChange = onToggleActive,
                            enabled = !isBusy
                        )
                        Text(
                            text = if (member.active) "Active Access" else "Suspended",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (member.active) {
                                LocalBSquareColors.current.paid
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                    }
                    Row {
                        IconButton(
                            onClick = onEdit,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("team_edit_${member.memberKey}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit role",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("team_delete_${member.memberKey}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Remove member",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamMemberEditorDialog(
    initialMember: TeamMember?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        displayName: String,
        email: String,
        phone: String,
        role: UserRole,
        active: Boolean,
        existingMemberKey: String?
    ) -> Unit
) {
    val isEditing = initialMember != null
    var displayName by remember { mutableStateOf(initialMember?.displayName.orEmpty()) }
    var emailInput by remember { mutableStateOf(initialMember?.email.orEmpty()) }
    var selectedRole by remember { mutableStateOf(initialMember?.parsedRole ?: UserRole.ACCOUNTANT) }
    var active by remember { mutableStateOf(initialMember?.active ?: true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditing) "Update User Access" else "Add Team User",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = {
                        errorMessage = null
                        displayName = it.take(100)
                    },
                    label = { Text("Full Name *") },
                    placeholder = { Text("e.g. Priya Sharma") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("team_member_name_input")
                )

                if (!isEditing) {
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = {
                            errorMessage = null
                            emailInput = it.take(120)
                        },
                        label = { Text("Google Account Email *") },
                        placeholder = { Text("accountant@bsquare.in") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("team_member_email_input")
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "Login Email: ${initialMember?.memberKey}",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                Text(
                    text = "Assign Access Role",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                UserRole.entries.forEach { role ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedRole = role }
                            .testTag("team_role_option_${role.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selectedRole == role) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selectedRole == role) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedRole == role,
                                onClick = { selectedRole = role }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = role.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = role.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = displayName.trim()
                    if (cleanName.isEmpty()) {
                        errorMessage = "Please enter the user's full name."
                        return@Button
                    }
                    if (!isEditing) {
                        val cleanEmail = MemberIdentityUtils.normalizeEmail(emailInput)
                        if (!cleanEmail.contains("@") || !MemberIdentityUtils.isValidMemberKey(cleanEmail)) {
                            errorMessage = "Enter a valid Google email address."
                            return@Button
                        }
                        onSave(cleanName, cleanEmail, "", selectedRole, active, null)
                    } else {
                        onSave(
                            cleanName,
                            initialMember?.email.orEmpty(),
                            initialMember?.phone.orEmpty(),
                            selectedRole,
                            active,
                            initialMember?.memberKey
                        )
                    }
                },
                enabled = !isBusy,
                modifier = Modifier.testTag("team_save_member_button")
            ) {
                Text(if (isEditing) "Save Role" else "Add User")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun RolePermissionsReferenceCard() {
    val semantic = LocalBSquareColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = semantic.gold,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "ROLE PERMISSIONS MATRIX",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.gold,
                    fontWeight = FontWeight.Bold
                )
            }
            UserRole.entries.forEachIndexed { idx, role ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    RoleBadge(role = role)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = role.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun RoleBadge(role: UserRole) {
    val semantic = LocalBSquareColors.current
    val (fg: Color, bg: Color) = when (role) {
        UserRole.ADMIN -> semantic.heroBanner to semantic.goldContainer
        UserRole.ACCOUNTANT -> semantic.paid to semantic.paidContainer
        UserRole.MANAGER -> semantic.issued to semantic.issuedContainer
        UserRole.STAFF -> semantic.partial to semantic.partialContainer
        UserRole.VIEWER -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg
    ) {
        Text(
            text = role.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}
