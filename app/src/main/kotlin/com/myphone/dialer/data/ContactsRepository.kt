package com.myphone.dialer.data

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.contacts.DuplicateContactGroup
import com.myphone.dialer.domain.contacts.UnformattedNumberItem
import com.myphone.dialer.domain.search.SearchableContact
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

data class SyncContactAccount(
    val accountName: String,
    val accountType: String,
    val displayLabel: String,
    val contactCount: Int = 0,
    val isGoogleAccount: Boolean = accountType.equals(ContactsRepository.GOOGLE_ACCOUNT_TYPE, ignoreCase = true),
)

data class LocalContactsMigrationResult(
    val migratedCount: Int,
    val skippedDuplicateCount: Int,
    val failedCount: Int,
) {
    val totalProcessed: Int get() = migratedCount + skippedDuplicateCount + failedCount
}

data class ContactsSyncStatus(
    val enabled: Boolean = true,
    val hasReadPermission: Boolean = false,
    val hasWritePermission: Boolean = false,
    val availableAccounts: List<SyncContactAccount> = emptyList(),
    val activeAccountName: String? = null,
    val activeAccountType: String? = null,
    val activeAccountLabel: String = "Device only",
    val isDeviceOnlyOverride: Boolean = false,
    val permanentLocalCount: Int = 0,
    val systemContactsCount: Int = 0,
    val lastSyncedAtMillis: Long = 0L,
)

data class ContactPhone(
    val number: String,
    val label: String = "Mobile",
    /** The contact's default number (Android's "super primary" phone): calling the contact uses it. */
    val isDefault: Boolean = false,
)

data class PhoneContact(
    val id: Long,
    val displayName: String,
    val phones: List<ContactPhone>,
    val isFavorite: Boolean = false,
    val photoUri: String? = null,
    val lookupKey: String? = null,
    val email: String = "",
    val notes: String = "",
    val isLocalOnly: Boolean = false,
    val preferredSimId: String? = null,
    val preferredSimLabel: String? = null,
    val expiresAtMillis: Long? = null,
    val postalAddress: String? = null,
    val birthday: String? = null,
    val anniversary: String? = null,
    /** Nicknames saved on the contact ("Mom", "Bhai"), matched by search and the dialpad. */
    val nicknames: List<String> = emptyList(),
) {
    val primaryNumber: String
        get() = phones.firstOrNull()?.number.orEmpty()

    /** The number calls to this contact go to without asking, if one is set. */
    val defaultPhone: ContactPhone?
        get() = phones.firstOrNull { it.isDefault }

    fun toSearchable(): SearchableContact = SearchableContact(
        id = id,
        displayName = displayName,
        phoneNumbers = phones.map { it.number },
        isFavorite = isFavorite,
        photoUri = photoUri,
        lookupKey = lookupKey,
        nicknames = nicknames,
    )
}

class ContactsRepository(
    private val context: Context,
    private val dbHelper: AppDatabaseHelper,
    private val settingsRepository: SettingsRepository? = null,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val _contacts = MutableStateFlow<List<PhoneContact>>(emptyList())
    val contactsFlow: StateFlow<List<PhoneContact>> = _contacts.asStateFlow()

    private val _syncStatus = MutableStateFlow(ContactsSyncStatus())
    val syncStatusFlow: StateFlow<ContactsSyncStatus> = _syncStatus.asStateFlow()

    @Volatile
    private var syncEnabled: Boolean = settingsRepository?.currentSettings?.contactsSyncEnabled ?: true

    @Volatile
    private var preferredAccountName: String = settingsRepository?.currentSettings?.contactsSyncAccountName.orEmpty()

    @Volatile
    private var preferredAccountType: String = settingsRepository?.currentSettings?.contactsSyncAccountType.orEmpty()

    @Volatile
    private var observerRegistered = false

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var observerRefreshJob: kotlinx.coroutines.Job? = null
    private val observerJobLock = Any()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (!syncEnabled) return
            // Sync bursts trigger many notifications; re-read the contacts provider off the main thread.
            synchronized(observerJobLock) {
                observerRefreshJob?.cancel()
                observerRefreshJob = syncScope.launch {
                    kotlinx.coroutines.delay(250L)
                    runCatchingLogged { refresh() }
                }
            }
        }
    }

    init {
        settingsRepository?.let { repo ->
            val snapshot = repo.currentSettings
            syncEnabled = snapshot.contactsSyncEnabled
            preferredAccountName = snapshot.contactsSyncAccountName
            preferredAccountType = snapshot.contactsSyncAccountType
            syncScope.launch {
                repo.settingsFlow.collect { s ->
                    val changed = s.contactsSyncEnabled != syncEnabled ||
                        s.contactsSyncAccountName != preferredAccountName ||
                        s.contactsSyncAccountType != preferredAccountType
                    if (changed) {
                        setSyncConfig(
                            enabled = s.contactsSyncEnabled,
                            accountName = s.contactsSyncAccountName,
                            accountType = s.contactsSyncAccountType,
                        )
                    }
                }
            }
        }
        syncObserverRegistration()
        // The address book loads in the background: building the app (also when Android starts it
        // for an incoming call) must not wait for it. Single-number lookups ask the provider until
        // it is loaded; screens update when it arrives.
        if (com.myphone.dialer.system.BackgroundWork.runInline) refresh() else syncScope.launch { runCatchingLogged { ensureLoaded() } }
    }

    @Volatile
    private var loadedOnce = false

    /** Loads the contacts list now if it hasn't been loaded yet (call from a background thread). */
    fun ensureLoaded() {
        if (loadedOnce) return
        synchronized(this) { if (!loadedOnce) refresh() }
    }

    fun isSyncEnabled(): Boolean = syncEnabled

    fun setSyncConfig(
        enabled: Boolean,
        accountName: String = preferredAccountName,
        accountType: String = preferredAccountType,
    ) {
        syncEnabled = enabled
        preferredAccountName = accountName.trim()
        preferredAccountType = accountType.trim()
        syncObserverRegistration()
        refresh()
    }

    private fun syncObserverRegistration() {
        if (!syncEnabled) {
            if (observerRegistered) {
                runCatchingLogged { context.contentResolver.unregisterContentObserver(observer) }
                observerRegistered = false
            }
            return
        }
        ensureObserverRegistered()
    }

    private fun ensureObserverRegistered() {
        // Runs on a background thread when settings change; a failed permission lookup (e.g. while
        // the app is shutting down) must not crash it.
        val canRead = runCatchingLogged { hasReadContactsPermission() }.getOrDefault(false)
        if (!syncEnabled || observerRegistered || !canRead) return
        runCatchingLogged {
            context.contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                observer,
            )
            observerRegistered = true
        }
    }

    fun hasReadContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWriteContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun discoverSystemContactAccounts(): List<SyncContactAccount> {
        if (!hasReadContactsPermission()) return emptyList()
        return runCatchingLogged {
            val counts = linkedMapOf<Pair<String, String>, Int>()
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.RawContacts.ACCOUNT_NAME,
                    ContactsContract.RawContacts.ACCOUNT_TYPE,
                ),
                "${ContactsContract.RawContacts.DELETED} = 0 AND " +
                    "${ContactsContract.RawContacts.ACCOUNT_NAME} IS NOT NULL AND " +
                    "${ContactsContract.RawContacts.ACCOUNT_TYPE} IS NOT NULL",
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)?.trim().orEmpty()
                    val type = cursor.getString(1)?.trim().orEmpty()
                    if (name.isEmpty() || type.isEmpty()) continue
                    if (isReadOnlyThirdPartyAccountType(type)) continue
                    // SIM cards keep only a name and number: never save new contacts there.
                    if (isSimAccountType(type)) continue
                    val key = name to type
                    counts[key] = (counts[key] ?: 0) + 1
                }
            }
            // A Google account signed in on the phone but still without contacts is a valid target too.
            runCatchingLogged {
                android.accounts.AccountManager.get(context).getAccountsByType(GOOGLE_ACCOUNT_TYPE)
                    .forEach { account -> counts.putIfAbsent(account.name to account.type, 0) }
            }
            counts.entries
                .map { (pair, count) ->
                    val (name, type) = pair
                    val isGoogle = type.equals(GOOGLE_ACCOUNT_TYPE, ignoreCase = true)
                    SyncContactAccount(
                        accountName = name,
                        accountType = type,
                        displayLabel = when {
                            isGoogle -> "Google · $name"
                            isDeviceLocalAccountType(type) -> "Phone (this device)"
                            else -> name
                        },
                        contactCount = count,
                        isGoogleAccount = isGoogle,
                    )
                }
                .sortedWith(
                    compareByDescending<SyncContactAccount> { it.isGoogleAccount }
                        .thenByDescending { it.contactCount }
                        .thenBy { it.accountName.lowercase(Locale.ROOT) },
                )
        }.getOrDefault(emptyList())
    }

    /**
     * Resolves the `(accountName, accountType)` target for newly created system contacts,
     * returning `null to null` when Device-only is explicitly selected or no writable account exists.
     */
    fun resolveTargetSyncAccount(
        discoveredAccounts: List<SyncContactAccount> = discoverSystemContactAccounts(),
    ): Pair<String?, String?> {
        if (!syncEnabled) return null to null
        val prefName = preferredAccountName.trim()
        val prefType = preferredAccountType.trim()
        if (prefName == DEVICE_ONLY_ACCOUNT_SENTINEL) {
            return null to null
        }
        if (prefName.isNotEmpty() && prefType.isNotEmpty() && isAccountPresent(prefName, prefType, discoveredAccounts)) {
            return prefName to prefType
        }
        // A saved account that is no longer on this phone (removed, or restored from another device)
        // must not receive contacts: ContactsProvider purges raw contacts of absent accounts.
        val google = discoveredAccounts.firstOrNull { it.isGoogleAccount }
        if (google != null) {
            return google.accountName to google.accountType
        }
        val firstWritable = discoveredAccounts.firstOrNull()
        return if (firstWritable != null) {
            firstWritable.accountName to firstWritable.accountType
        } else {
            null to null
        }
    }

    private fun isAccountPresent(
        name: String,
        type: String,
        discoveredAccounts: List<SyncContactAccount>,
    ): Boolean {
        if (discoveredAccounts.any { it.accountName == name && it.accountType == type }) return true
        // Accounts with no contacts yet are not "discovered"; READ_CONTACTS makes contact-syncing
        // account types visible to AccountManager, so confirm the account still exists there.
        return runCatchingLogged {
            android.accounts.AccountManager.get(context).getAccountsByType(type).any { it.name == name }
        }.getOrDefault(false)
    }

    @Synchronized
    fun refresh(nowMillis: Long = nowProvider()) {
        syncObserverRegistration()
        val hasRead = hasReadContactsPermission()
        val hasWrite = hasWriteContactsPermission()
        val systemContacts = if (syncEnabled && hasRead) querySystemContacts() else emptyList()
        val localContacts = readLocalContacts(nowMillis = nowMillis, includeExpired = false)
        _contacts.value = (systemContacts + localContacts).sortedBy {
            it.displayName.lowercase(Locale.ROOT)
        }
        systemContactsLoaded = syncEnabled && hasRead
        loadedOnce = true
        val discoveredAccounts = if (syncEnabled && hasRead) discoverSystemContactAccounts() else emptyList()
        val (activeName, activeType) = resolveTargetSyncAccount(discoveredAccounts)
        val isDeviceOverride = preferredAccountName == DEVICE_ONLY_ACCOUNT_SENTINEL
        val activeLabel = when {
            !syncEnabled -> "Off (local only)"
            isDeviceOverride -> "Device only"
            !activeName.isNullOrBlank() && activeType.equals(GOOGLE_ACCOUNT_TYPE, ignoreCase = true) ->
                "Google · $activeName"
            !activeName.isNullOrBlank() -> activeName
            else -> "Device contacts"
        }
        val permanentLocalCount = localContacts.count { it.expiresAtMillis == null }
        _syncStatus.value = ContactsSyncStatus(
            enabled = syncEnabled,
            hasReadPermission = hasRead,
            hasWritePermission = hasWrite,
            availableAccounts = discoveredAccounts,
            activeAccountName = activeName,
            activeAccountType = activeType,
            activeAccountLabel = activeLabel,
            isDeviceOnlyOverride = isDeviceOverride,
            permanentLocalCount = permanentLocalCount,
            systemContactsCount = systemContacts.size,
            lastSyncedAtMillis = if (syncEnabled && hasRead) nowMillis else _syncStatus.value.lastSyncedAtMillis,
        )
    }

    /**
     * Migrates permanent (non-TTL) MyPhone local contacts into Android ContactsContract under
     * the currently active sync account (e.g., Google Contacts), skipping duplicates and leaving
     * auto-expiring Temporary (TTL) contacts safely local-only.
     */
    fun migratePermanentLocalContactsToSystem(nowMillis: Long = nowProvider()): LocalContactsMigrationResult {
        if (!syncEnabled || !hasWriteContactsPermission()) {
            return LocalContactsMigrationResult(0, 0, 0)
        }
        val permanentLocals = readLocalContacts(nowMillis = nowMillis, includeExpired = false)
            .filter { it.expiresAtMillis == null }
        if (permanentLocals.isEmpty()) {
            return LocalContactsMigrationResult(0, 0, 0)
        }

        val existingSystem = if (hasReadContactsPermission()) querySystemContacts() else emptyList()
        val existingPhoneKeys = existingSystem.flatMap { c ->
            c.phones.mapNotNull { p ->
                PhoneNumberNormalizer.normalizeLookupKey(p.number)
                    .ifEmpty { PhoneNumberNormalizer.sanitizeIncomingHandle(p.number) }
                    .takeIf(String::isNotEmpty)
            }
        }.toMutableSet()

        val (targetAccountName, targetAccountType) = resolveTargetSyncAccount()
        var migrated = 0
        var skipped = 0
        var failed = 0
        val db = dbHelper.writableDatabase

        for (local in permanentLocals) {
            val primaryPhone = local.primaryNumber.trim()
            val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(primaryPhone)
                .ifEmpty { PhoneNumberNormalizer.sanitizeIncomingHandle(primaryPhone) }
            if (phoneKey.isNotEmpty() && phoneKey in existingPhoneKeys) {
                skipped++
                continue
            }
            val inserted = insertSystemContact(
                name = local.displayName.trim(),
                phone = primaryPhone,
                numberType = local.phones.firstOrNull()?.label ?: "Mobile",
                email = local.email.trim(),
                isFavorite = local.isFavorite,
                postalAddress = local.postalAddress.orEmpty().trim(),
                notes = local.notes.trim(),
                birthday = local.birthday.orEmpty().trim(),
                anniversary = local.anniversary.orEmpty().trim(),
                accountName = targetAccountName,
                accountType = targetAccountType,
            )
            if (inserted) {
                val localId = -local.id
                db.delete(
                    AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                    "id = ?",
                    arrayOf(localId.toString()),
                )
                if (phoneKey.isNotEmpty()) existingPhoneKeys.add(phoneKey)
                migrated++
            } else {
                failed++
            }
        }
        refresh(nowMillis)
        return LocalContactsMigrationResult(
            migratedCount = migrated,
            skippedDuplicateCount = skipped,
            failedCount = failed,
        )
    }

    fun isSavedPhoneNumber(rawNumber: String?, nowMillis: Long = nowProvider()): Boolean {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty()) return false

        val queryCandidates = PhoneNumberNormalizer.expandMatchCandidates(
            raw = sanitized,
            patternStartsWithPlus = false,
        ).toSet()

        if (readLocalContacts(nowMillis = nowMillis, includeExpired = false).any { contact ->
                contact.phones.any { phone ->
                    val phoneCandidates = PhoneNumberNormalizer.expandMatchCandidates(
                        raw = phone.number,
                        patternStartsWithPlus = false,
                    )
                    phoneCandidates.any { it in queryCandidates }
                }
            }
        ) {
            return true
        }

        // 2. Check Android ContactsContract PhoneLookup (only when sync is enabled)
        return isNumberInSystemContacts(sanitized)
    }

    private fun isNumberInSystemContacts(sanitizedNumber: String): Boolean {
        if (sanitizedNumber.isEmpty() || !syncEnabled || !hasReadContactsPermission()) return false
        return runCatchingLogged {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(sanitizedNumber),
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null,
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        }.getOrDefault(false)
    }

    fun lookupDisplayName(rawNumber: String?, nowMillis: Long = nowProvider()): String? {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty()) return null
        val queryCandidates = PhoneNumberNormalizer.expandMatchCandidates(
            raw = sanitized,
            patternStartsWithPlus = false,
        ).toSet()

        val activeLocalMatch = readLocalContacts(nowMillis = nowMillis, includeExpired = false).firstOrNull { contact ->
            contact.phones.any { phone ->
                val phoneCandidates = PhoneNumberNormalizer.expandMatchCandidates(
                    raw = phone.number,
                    patternStartsWithPlus = false,
                )
                phoneCandidates.any { it in queryCandidates }
            }
        }
        if (activeLocalMatch != null) return activeLocalMatch.displayName

        val cachedMatch = _contacts.value.firstOrNull { contact ->
            (contact.expiresAtMillis == null || nowMillis < contact.expiresAtMillis) &&
                contact.phones.any { phone ->
                    val phoneCandidates = PhoneNumberNormalizer.expandMatchCandidates(
                        raw = phone.number,
                        patternStartsWithPlus = false,
                    )
                    phoneCandidates.any { it in queryCandidates }
                }
        }
        if (cachedMatch != null) return cachedMatch.displayName

        if (!syncEnabled || !hasReadContactsPermission()) return null
        return runCatchingLogged {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(sanitized),
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    /** True once the address book has been read into [contactsFlow] (so a miss there is a real miss). */
    @Volatile
    private var systemContactsLoaded = false

    /**
     * Name lookup for many numbers at once (a call-log reload): local and saved contacts are indexed
     * once and each number is resolved once. Asking Android's contacts provider number by number
     * (what [lookupDisplayName] does) only happens before the address book has been loaded.
     */
    fun displayNameResolver(nowMillis: Long = nowProvider()): (String?) -> String? {
        val index = HashMap<String, String>()
        fun addContact(contact: PhoneContact) {
            contact.phones.forEach { phone ->
                PhoneNumberNormalizer.expandMatchCandidates(raw = phone.number, patternStartsWithPlus = false)
                    .forEach { key -> index.putIfAbsent(key, contact.displayName) }
            }
        }
        // Same precedence as lookupDisplayName: active local contacts first, then saved contacts.
        readLocalContacts(nowMillis = nowMillis, includeExpired = false).forEach(::addContact)
        _contacts.value
            .filter { it.expiresAtMillis == null || nowMillis < it.expiresAtMillis }
            .forEach(::addContact)
        val askProvider = !systemContactsLoaded
        val memo = HashMap<String, String?>()
        return { raw ->
            val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(raw)
            if (sanitized.isEmpty()) {
                null
            } else {
                memo.getOrPut(sanitized) {
                    PhoneNumberNormalizer.expandMatchCandidates(raw = sanitized, patternStartsWithPlus = false)
                        .firstNotNullOfOrNull { index[it] }
                        ?: if (askProvider) lookupDisplayName(sanitized, nowMillis) else null
                }
            }
        }
    }

    fun lookupContactByNumber(rawNumber: String?, nowMillis: Long = nowProvider()): PhoneContact? {
        val sanitized = PhoneNumberNormalizer.sanitizeIncomingHandle(rawNumber)
        if (sanitized.isEmpty()) return null

        readLocalContacts(nowMillis = nowMillis, includeExpired = false).firstOrNull { contact ->
            contact.phones.any { phone ->
                PhoneNumberNormalizer.numbersMatch(phone.number, sanitized)
            }
        }?.let { return it }

        _contacts.value.firstOrNull { contact ->
            (contact.expiresAtMillis == null || nowMillis < contact.expiresAtMillis) &&
                contact.phones.any { phone ->
                    PhoneNumberNormalizer.numbersMatch(phone.number, sanitized)
                }
        }?.let { return it }

        if (!syncEnabled || !hasReadContactsPermission()) return null
        // Indexed caller-ID lookup (the same one Android's own dialer uses) instead of materializing the
        // whole address book: for unknown callers, the common spam case, this used to read every contact.
        val contactId = when (val lookup = phoneLookupContactId(sanitized)) {
            PhoneLookupResult.NotFound -> return null
            is PhoneLookupResult.Found -> lookup.contactId
            PhoneLookupResult.Unavailable -> null
        }
        val candidates = if (contactId != null) querySystemContacts(onlyContactId = contactId) else querySystemContacts()
        return candidates.firstOrNull { it.id == contactId }
            ?: candidates.firstOrNull { contact ->
                contact.phones.any { phone -> PhoneNumberNormalizer.numbersMatch(phone.number, sanitized) }
            }
    }

    private sealed interface PhoneLookupResult {
        data class Found(val contactId: Long) : PhoneLookupResult
        data object NotFound : PhoneLookupResult
        data object Unavailable : PhoneLookupResult
    }

    private fun phoneLookupContactId(sanitized: String): PhoneLookupResult = runCatchingLogged {
        val lookupUri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(sanitized))
        val cursor = context.contentResolver.query(
            lookupUri,
            arrayOf(ContactsContract.PhoneLookup._ID),
            null,
            null,
            null,
        ) ?: return@runCatchingLogged PhoneLookupResult.Unavailable
        cursor.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) PhoneLookupResult.Found(c.getLong(0)) else PhoneLookupResult.NotFound
        }
    }.getOrDefault(PhoneLookupResult.Unavailable)

    fun saveContact(
        displayName: String,
        phoneNumber: String,
        numberType: String = "Mobile",
        isFavorite: Boolean = false,
        email: String = "",
        notes: String? = null,
        existingContact: PhoneContact? = null,
        expiresAtMillis: Long? = null,
        postalAddress: String = existingContact?.postalAddress.orEmpty(),
        birthday: String? = existingContact?.birthday,
        anniversary: String? = existingContact?.anniversary,
    ): Boolean {
        val cleanName = displayName.trim()
        val cleanPhone = phoneNumber.trim()
        if (cleanName.isEmpty() || cleanPhone.isEmpty()) return false
        val resolvedNotes = (notes ?: existingContact?.notes.orEmpty()).trim()

        val forceLocalForTtl = !syncEnabled || expiresAtMillis != null || existingContact?.isLocalOnly == true

        if (!forceLocalForTtl && existingContact != null && !existingContact.isLocalOnly && hasWriteContactsPermission()) {
            val updated = updateSystemContact(
                contactId = existingContact.id,
                name = cleanName,
                phone = cleanPhone,
                numberType = numberType,
                isFavorite = isFavorite,
                email = email.trim(),
                postalAddress = postalAddress.trim(),
                notes = resolvedNotes,
                birthday = birthday,
                anniversary = anniversary,
                originalPhone = existingContact.primaryNumber,
            )
            if (updated) {
                refresh()
                return true
            }
        }

        if (!forceLocalForTtl && existingContact == null && hasWriteContactsPermission()) {
            val (targetAccountName, targetAccountType) = resolveTargetSyncAccount()
            val inserted = insertSystemContact(
                name = cleanName,
                phone = cleanPhone,
                numberType = numberType,
                email = email.trim(),
                isFavorite = isFavorite,
                postalAddress = postalAddress.trim(),
                notes = resolvedNotes,
                birthday = birthday?.trim().orEmpty(),
                anniversary = anniversary?.trim().orEmpty(),
                accountName = targetAccountName,
                accountType = targetAccountType,
            )
            if (inserted) {
                refresh()
                return true
            }
        }

        // Local SQLite persistence (used for temporary TTL contacts, local contacts, or when ContactsProvider is unavailable)
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("display_name", cleanName)
            put("phone_number", cleanPhone)
            put("number_type", numberType.trim().ifEmpty { "Mobile" })
            put("is_favorite", if (isFavorite) 1 else 0)
            put("email", email.trim())
            put("notes", resolvedNotes)
            put("postal_address", postalAddress.trim())
            val cleanBirthday = birthday?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanBirthday != null) {
                put("birthday", cleanBirthday)
            } else {
                putNull("birthday")
            }
            val cleanAnniversary = anniversary?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanAnniversary != null) {
                put("anniversary", cleanAnniversary)
            } else {
                putNull("anniversary")
            }
            put("created_at_millis", nowProvider())
            if (expiresAtMillis != null) {
                put("expires_at_millis", expiresAtMillis)
            } else {
                putNull("expires_at_millis")
            }
        }
        if (existingContact != null && existingContact.isLocalOnly) {
            val localId = -existingContact.id
            db.update(
                AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                values,
                "id = ?",
                arrayOf(localId.toString()),
            )
        } else {
            db.insert(AppDatabaseHelper.TABLE_LOCAL_CONTACTS, null, values)
        }
        refresh()
        return true
    }

    fun purgeExpiredLocalContacts(nowMillis: Long = nowProvider()): Int {
        val deleted = dbHelper.writableDatabase.delete(
            AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
            "expires_at_millis IS NOT NULL AND expires_at_millis <= ?",
            arrayOf(nowMillis.toString()),
        )
        refresh(nowMillis)
        return deleted
    }

    fun getLocalContactsSnapshot(
        includeExpired: Boolean = false,
        nowMillis: Long = nowProvider(),
    ): List<PhoneContact> = readLocalContacts(nowMillis = nowMillis, includeExpired = includeExpired)

    fun restoreLocalContacts(
        contacts: List<PhoneContact>,
        nowMillis: Long = nowProvider(),
    ): Int {
        if (contacts.isEmpty()) return 0
        val existing = readLocalContacts(nowMillis = nowMillis, includeExpired = true)
        val existingKeys = existing.map { c ->
            c.displayName.trim().lowercase(Locale.ROOT) to
                PhoneNumberNormalizer.sanitizeIncomingHandle(c.primaryNumber)
        }.toMutableSet()

        val db = dbHelper.writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            for (c in contacts) {
                if (c.expiresAtMillis != null && c.expiresAtMillis <= nowMillis) continue
                val cleanName = c.displayName.trim()
                val cleanPhone = c.primaryNumber.trim()
                if (cleanName.isEmpty() || cleanPhone.isEmpty()) continue
                val key = cleanName.lowercase(Locale.ROOT) to
                    PhoneNumberNormalizer.sanitizeIncomingHandle(cleanPhone)
                if (key in existingKeys) continue
                // Already saved in the phone's contacts (e.g. moved to Google since the backup).
                if (isNumberInSystemContacts(key.second)) continue

                val values = ContentValues().apply {
                    put("display_name", cleanName)
                    put("phone_number", cleanPhone)
                    put("number_type", c.phones.firstOrNull()?.label?.trim().orEmpty().ifEmpty { "Mobile" })
                    put("is_favorite", if (c.isFavorite) 1 else 0)
                    put("email", c.email.trim())
                    put("notes", c.notes.trim())
                    put("postal_address", c.postalAddress?.trim().orEmpty())
                    val cleanBirthday = c.birthday?.trim()?.takeIf { it.isNotEmpty() }
                    if (cleanBirthday != null) {
                        put("birthday", cleanBirthday)
                    } else {
                        putNull("birthday")
                    }
                    val cleanAnniversary = c.anniversary?.trim()?.takeIf { it.isNotEmpty() }
                    if (cleanAnniversary != null) {
                        put("anniversary", cleanAnniversary)
                    } else {
                        putNull("anniversary")
                    }
                    put("created_at_millis", nowMillis)
                    if (c.expiresAtMillis != null) {
                        put("expires_at_millis", c.expiresAtMillis)
                    } else {
                        putNull("expires_at_millis")
                    }
                }
                if (db.insert(AppDatabaseHelper.TABLE_LOCAL_CONTACTS, null, values) > 0L) {
                    existingKeys.add(key)
                    inserted++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        if (inserted > 0) {
            refresh(nowMillis)
        }
        return inserted
    }

    fun toggleFavorite(contact: PhoneContact) {
        val targetFav = !contact.isFavorite
        if (contact.isLocalOnly) {
            val localId = -contact.id
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put("is_favorite", if (targetFav) 1 else 0)
            }
            db.update(
                AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                values,
                "id = ?",
                arrayOf(localId.toString()),
            )
        } else if (hasWriteContactsPermission()) {
            runCatchingLogged {
                val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.id)
                val values = ContentValues().apply {
                    put(ContactsContract.Contacts.STARRED, if (targetFav) 1 else 0)
                }
                context.contentResolver.update(uri, values, null, null)
            }
        }
        refresh()
    }

    /**
     * Makes [number] the contact's default number: Android's "super primary" phone, the same flag
     * Google Contacts and other dialers use, so the choice syncs with the contact. Calls to the
     * contact then go straight to it. Returns false without contacts write access or when the
     * number isn't on the contact.
     */
    fun setDefaultNumber(contact: PhoneContact, number: String): Boolean {
        if (contact.isLocalOnly || !hasWriteContactsPermission()) return false
        val wanted = PhoneNumberNormalizer.sanitizeIncomingHandle(number)
        val rows = phoneDataRows(contact.id)
        val matching = rows.filter { PhoneNumberNormalizer.sanitizeIncomingHandle(it.number) == wanted }
        if (matching.isEmpty()) return false
        // The same number can sit on several linked raw contacts (Google, WhatsApp): mark the copy in
        // the account MyPhone edits.
        val editableRaw = editableRawContactId(contact.id)
        val target = matching.firstOrNull { it.rawContactId == editableRaw } ?: matching.first()
        val ok = runCatchingLogged {
            rows.filter { it.dataId != target.dataId && it.isSuperPrimary }.forEach { clearPrimaryFlags(it.dataId) }
            val values = ContentValues().apply {
                put(ContactsContract.Data.IS_PRIMARY, 1)
                put(ContactsContract.Data.IS_SUPER_PRIMARY, 1)
            }
            context.contentResolver.update(
                ContactsContract.Data.CONTENT_URI,
                values,
                "${ContactsContract.Data._ID} = ?",
                arrayOf(target.dataId.toString()),
            ) > 0
        }.getOrDefault(false)
        if (ok) refresh()
        return ok
    }

    /** Removes the contact's default number, so calling the contact asks which number again. */
    fun clearDefaultNumber(contact: PhoneContact): Boolean {
        if (contact.isLocalOnly || !hasWriteContactsPermission()) return false
        val ok = runCatchingLogged {
            phoneDataRows(contact.id).filter { it.isSuperPrimary || it.isPrimary }.forEach { clearPrimaryFlags(it.dataId) }
            true
        }.getOrDefault(false)
        if (ok) refresh()
        return ok
    }

    private fun clearPrimaryFlags(dataId: Long) {
        val values = ContentValues().apply {
            put(ContactsContract.Data.IS_PRIMARY, 0)
            put(ContactsContract.Data.IS_SUPER_PRIMARY, 0)
        }
        context.contentResolver.update(
            ContactsContract.Data.CONTENT_URI,
            values,
            "${ContactsContract.Data._ID} = ?",
            arrayOf(dataId.toString()),
        )
    }

    private data class PhoneDataRow(
        val dataId: Long,
        val rawContactId: Long,
        val number: String,
        val isPrimary: Boolean,
        val isSuperPrimary: Boolean,
    )

    private fun phoneDataRows(contactId: Long): List<PhoneDataRow> = runCatchingLogged {
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.RAW_CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.Data.IS_PRIMARY,
                ContactsContract.Data.IS_SUPER_PRIMARY,
            ),
            "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
            arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE),
            "${ContactsContract.Data._ID} ASC",
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val number = c.getString(2)?.trim().orEmpty()
                    if (number.isEmpty()) continue
                    add(PhoneDataRow(c.getLong(0), c.getLong(1), number, c.getInt(3) != 0, c.getInt(4) != 0))
                }
            }
        }.orEmpty()
    }.getOrDefault(emptyList())

    fun deleteContact(contact: PhoneContact) {
        if (contact.isLocalOnly) {
            val localId = -contact.id
            dbHelper.writableDatabase.delete(
                AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                "id = ?",
                arrayOf(localId.toString()),
            )
        } else if (hasWriteContactsPermission()) {
            runCatchingLogged {
                val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.id)
                context.contentResolver.delete(uri, null, null)
            }
        }
        refresh()
    }

    suspend fun mergeDuplicateGroup(
        group: DuplicateContactGroup,
        contactTagsRepository: ContactTagsRepository? = null,
        contactUpiRepository: ContactUpiRepository? = null,
    ): Boolean {
        val primary = group.primaryContact
        val duplicates = group.duplicateContacts
        if (duplicates.isEmpty()) return false
        val targetNumber = primary.primaryNumber.trim()

        val mergedEmail = primary.email.ifBlank {
            duplicates.firstOrNull { it.email.isNotBlank() }?.email.orEmpty()
        }
        val primaryNormalizedPhones = primary.phones
            .mapNotNull { PhoneNumberNormalizer.normalizeLookupKey(it.number).ifEmpty { it.number.trim() }.takeIf(String::isNotEmpty) }
            .toMutableSet()
        val extraPhonesToPreserve = mutableListOf<ContactPhone>()
        for (dup in duplicates) {
            for (phone in dup.phones) {
                val cleanNum = phone.number.trim()
                if (cleanNum.isEmpty()) continue
                val key = PhoneNumberNormalizer.normalizeLookupKey(cleanNum).ifEmpty { cleanNum }
                if (primaryNormalizedPhones.add(key)) {
                    extraPhonesToPreserve.add(ContactPhone(number = cleanNum, label = phone.label.ifBlank { "Mobile" }))
                }
            }
        }

        val baseMergedNotes = listOf(primary.notes, *duplicates.map { it.notes }.toTypedArray())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("\n")
        val mergedNotes = if (primary.isLocalOnly && extraPhonesToPreserve.isNotEmpty()) {
            val altLine = "Alt phones: ${extraPhonesToPreserve.joinToString(", ") { it.number }}"
            if (baseMergedNotes.contains(altLine)) {
                baseMergedNotes
            } else {
                listOf(baseMergedNotes, altLine).filter { it.isNotBlank() }.joinToString("\n")
            }
        } else {
            baseMergedNotes
        }
        val mergedFavorite = primary.isFavorite || duplicates.any { it.isFavorite }
        val mergedAddress = primary.postalAddress?.takeIf { it.isNotBlank() }
            ?: duplicates.firstNotNullOfOrNull { it.postalAddress?.takeIf { a -> a.isNotBlank() } }
            ?: ""
        val mergedBirthday = primary.birthday?.takeIf { it.isNotBlank() }
            ?: duplicates.firstNotNullOfOrNull { it.birthday?.takeIf { b -> b.isNotBlank() } }
        val mergedAnniversary = primary.anniversary?.takeIf { it.isNotBlank() }
            ?: duplicates.firstNotNullOfOrNull { it.anniversary?.takeIf { a -> a.isNotBlank() } }

        if (targetNumber.isNotEmpty()) {
            duplicates.forEach { dup ->
                dup.phones.forEach { phone ->
                    contactTagsRepository?.getTagsForNumber(phone.number)?.forEach { tag ->
                        contactTagsRepository.addTag(targetNumber, tag)
                    }
                    val dupUpi = contactUpiRepository?.getUpiIdForNumber(phone.number)
                    if (!dupUpi.isNullOrBlank() && contactUpiRepository.getUpiIdForNumber(targetNumber).isNullOrBlank()) {
                        contactUpiRepository.setUpiId(targetNumber, dupUpi)
                    }
                }
            }
        }

        if (primary.isLocalOnly) {
            val localId = -primary.id
            val values = ContentValues().apply {
                put("is_favorite", if (mergedFavorite) 1 else 0)
                put("email", mergedEmail)
                put("notes", mergedNotes)
                put("postal_address", mergedAddress)
                if (!mergedBirthday.isNullOrBlank()) {
                    put("birthday", mergedBirthday)
                }
                if (!mergedAnniversary.isNullOrBlank()) {
                    put("anniversary", mergedAnniversary)
                }
            }
            dbHelper.writableDatabase.update(
                AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                values,
                "id = ?",
                arrayOf(localId.toString()),
            )
        } else {
            if (!hasWriteContactsPermission() || targetNumber.isEmpty()) {
                return false
            }
            val updated = updateSystemContact(
                contactId = primary.id,
                name = primary.displayName,
                phone = targetNumber,
                numberType = primary.phones.firstOrNull()?.label ?: "Mobile",
                isFavorite = mergedFavorite,
                email = mergedEmail,
                postalAddress = mergedAddress,
                notes = mergedNotes,
                birthday = mergedBirthday,
                anniversary = mergedAnniversary,
                originalPhone = targetNumber,
            )
            if (!updated) return false
            if (extraPhonesToPreserve.isNotEmpty()) {
                val added = addExtraPhonesToSystemContact(primary.id, extraPhonesToPreserve)
                if (!added) return false
            }
        }

        duplicates.forEach { dup ->
            if (dup.isLocalOnly) {
                dbHelper.writableDatabase.delete(
                    AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                    "id = ?",
                    arrayOf((-dup.id).toString()),
                )
            } else if (hasWriteContactsPermission() && !primary.isLocalOnly) {
                // Never delete a synced duplicate: the deletion propagates to the Google account and
                // drops every field not copied above (other emails, organization, photo, groups...).
                // Joining the raw contacts makes Android show one contact while keeping all data.
                linkSystemContacts(primaryContactId = primary.id, duplicateContactId = dup.id)
            }
        }
        refresh()
        return true
    }

    private fun rawContactIdsFor(contactId: Long): List<Long> = runCatchingLogged {
        val ids = mutableListOf<Long>()
        context.contentResolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.CONTACT_ID),
            "${ContactsContract.RawContacts.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val rawId = cursor.getLong(0)
                if (rawId > 0L && cursor.getLong(1) == contactId) ids.add(rawId)
            }
        }
        ids
    }.getOrDefault(emptyList())

    /** Tells the Contacts provider to aggregate both contacts' raw contacts into one visible contact. */
    private fun linkSystemContacts(primaryContactId: Long, duplicateContactId: Long): Boolean {
        val primaryRaw = rawContactIdsFor(primaryContactId).firstOrNull() ?: return false
        val duplicateRaws = rawContactIdsFor(duplicateContactId).filter { it != primaryRaw }
        if (duplicateRaws.isEmpty()) return false
        var linked = 0
        for (raw in duplicateRaws) {
            val values = ContentValues().apply {
                put(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
                put(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, primaryRaw)
                put(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, raw)
            }
            linked += runCatchingLogged {
                context.contentResolver.update(ContactsContract.AggregationExceptions.CONTENT_URI, values, null, null)
            }.getOrDefault(0)
        }
        return linked > 0
    }

    suspend fun normalizeNumbersToE164(items: List<UnformattedNumberItem>): Int {
        if (items.isEmpty()) return 0
        var updatedCount = 0
        val db = dbHelper.writableDatabase
        for (item in items) {
            val c = item.contact
            if (c.isLocalOnly) {
                val rows = db.update(
                    AppDatabaseHelper.TABLE_LOCAL_CONTACTS,
                    ContentValues().apply { put("phone_number", item.e164Number) },
                    "id = ? AND phone_number = ?",
                    arrayOf((-c.id).toString(), item.originalNumber),
                )
                if (rows > 0) updatedCount++
            } else if (hasWriteContactsPermission()) {
                val rows = runCatchingLogged {
                    context.contentResolver.update(
                        ContactsContract.Data.CONTENT_URI,
                        ContentValues().apply { put(ContactsContract.CommonDataKinds.Phone.NUMBER, item.e164Number) },
                        "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.Phone.NUMBER} = ?",
                        arrayOf(
                            c.id.toString(),
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                            item.originalNumber,
                        ),
                    )
                }.getOrDefault(0)
                if (rows > 0) updatedCount++
            }
        }
        if (updatedCount > 0) {
            refresh()
        }
        return updatedCount
    }

    /**
     * Builds [PhoneContact]s from the system Contacts provider. With [onlyContactId] every query is
     * restricted to that contact (caller-ID lookups), instead of reading the whole address book.
     */
    private fun querySystemContacts(onlyContactId: Long? = null): List<PhoneContact> {
        val idArgs = onlyContactId?.let { arrayOf(it.toString()) }
        return runCatchingLogged {
            val map = LinkedHashMap<Long, MutableContactBuilder>()
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
                ContactsContract.CommonDataKinds.Phone.STARRED,
                ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                onlyContactId?.let { "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?" },
                idArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val contactId = cursor.getLong(0)
                    val displayName = cursor.getString(1)?.trim().orEmpty()
                    val number = cursor.getString(2)?.trim().orEmpty()
                    if (number.isEmpty()) continue
                    val typeInt = cursor.getInt(3)
                    val customLabel = cursor.getString(4)
                    val label = ContactsContract.CommonDataKinds.Phone
                        .getTypeLabel(context.resources, typeInt, customLabel)
                        .toString()
                    val starred = cursor.getInt(5) != 0
                    val photoUri = cursor.getString(6)
                    val lookupKey = cursor.getString(7)
                    val isDefault = cursor.getInt(8) != 0

                    val builder = map.getOrPut(contactId) {
                        MutableContactBuilder(
                            id = contactId,
                            displayName = displayName.ifEmpty { number },
                            isFavorite = starred,
                            photoUri = photoUri,
                            lookupKey = lookupKey,
                        )
                    }
                    val normNew = PhoneNumberNormalizer.sanitizeIncomingHandle(number)
                    val sameIndex = builder.phones.indexOfFirst {
                        PhoneNumberNormalizer.sanitizeIncomingHandle(it.number) == normNew
                    }
                    if (sameIndex < 0) {
                        builder.phones.add(ContactPhone(number = number, label = label, isDefault = isDefault))
                    } else if (isDefault) {
                        // The same number on a linked copy (WhatsApp, a second account) is the default.
                        builder.phones[sameIndex] = builder.phones[sameIndex].copy(isDefault = true)
                    }
                }
            }
            if (map.isNotEmpty()) {
                runCatchingLogged {
                    val emailProjection = arrayOf(
                        ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Email.ADDRESS,
                    )
                    context.contentResolver.query(
                        ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                        emailProjection,
                        onlyContactId?.let { "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?" },
                        idArgs,
                        null,
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val contactId = cursor.getLong(0)
                            val addr = cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                            val builder = map[contactId]
                            if (builder != null && builder.email.isBlank()) {
                                builder.email = addr
                            }
                        }
                    }
                }
                runCatchingLogged {
                    val noteProjection = arrayOf(
                        ContactsContract.CommonDataKinds.Note.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Note.NOTE,
                    )
                    context.contentResolver.query(
                        ContactsContract.Data.CONTENT_URI,
                        noteProjection,
                        "${ContactsContract.Data.MIMETYPE} = ?" +
                            (if (onlyContactId != null) " AND ${ContactsContract.Data.CONTACT_ID} = ?" else ""),
                        arrayOf(ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE) + idArgs.orEmpty(),
                        null,
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val contactId = cursor.getLong(0)
                            val note = cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                            val builder = map[contactId]
                            if (builder != null && builder.notes.isBlank()) {
                                builder.notes = note
                            }
                        }
                    }
                }
                runCatchingLogged {
                    val postalProjection = arrayOf(
                        ContactsContract.CommonDataKinds.StructuredPostal.CONTACT_ID,
                        ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS,
                    )
                    context.contentResolver.query(
                        ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_URI,
                        postalProjection,
                        onlyContactId?.let { "${ContactsContract.CommonDataKinds.StructuredPostal.CONTACT_ID} = ?" },
                        idArgs,
                        null,
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val contactId = cursor.getLong(0)
                            val formatted = cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() }
                                ?: continue
                            val builder = map[contactId]
                            if (builder != null && builder.postalAddress.isNullOrBlank()) {
                                builder.postalAddress = formatted
                            }
                        }
                    }
                }
                runCatchingLogged {
                    val eventProjection = arrayOf(
                        ContactsContract.CommonDataKinds.Event.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Event.START_DATE,
                        ContactsContract.CommonDataKinds.Event.TYPE,
                    )
                    context.contentResolver.query(
                        ContactsContract.Data.CONTENT_URI,
                        eventProjection,
                        "${ContactsContract.Data.MIMETYPE} = ?" +
                            (if (onlyContactId != null) " AND ${ContactsContract.Data.CONTACT_ID} = ?" else ""),
                        arrayOf(ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE) + idArgs.orEmpty(),
                        null,
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val contactId = cursor.getLong(0)
                            val startDate = cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                            val eventType = cursor.getInt(2)
                            val builder = map[contactId] ?: continue
                            when (eventType) {
                                ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY ->
                                    if (builder.birthday.isNullOrBlank()) builder.birthday = startDate
                                ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY ->
                                    if (builder.anniversary.isNullOrBlank()) builder.anniversary = startDate
                            }
                        }
                    }
                }
                runCatchingLogged {
                    context.contentResolver.query(
                        ContactsContract.Data.CONTENT_URI,
                        arrayOf(
                            ContactsContract.CommonDataKinds.Nickname.CONTACT_ID,
                            ContactsContract.CommonDataKinds.Nickname.NAME,
                        ),
                        "${ContactsContract.Data.MIMETYPE} = ?" +
                            (if (onlyContactId != null) " AND ${ContactsContract.Data.CONTACT_ID} = ?" else ""),
                        arrayOf(ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE) + idArgs.orEmpty(),
                        null,
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val contactId = cursor.getLong(0)
                            val nickname = cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                            val builder = map[contactId] ?: continue
                            if (builder.nicknames.none { it.equals(nickname, ignoreCase = true) } &&
                                !nickname.equals(builder.displayName, ignoreCase = true)
                            ) {
                                builder.nicknames.add(nickname)
                            }
                        }
                    }
                }
            }
            map.values.map { it.build() }
        }.getOrDefault(emptyList())
    }

    private fun insertSystemContact(
        name: String,
        phone: String,
        numberType: String = "Mobile",
        email: String,
        isFavorite: Boolean,
        postalAddress: String = "",
        notes: String = "",
        birthday: String = "",
        anniversary: String = "",
        accountName: String? = null,
        accountType: String? = null,
    ): Boolean {
        val (phoneTypeInt, phoneCustomLabel) = mapPhoneTypeAndLabel(numberType)
        return runCatchingLogged {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, accountType)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, accountName)
                    .withValue(ContactsContract.RawContacts.STARRED, if (isFavorite) 1 else 0)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                    .build()
            )
            val phoneOp = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                )
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, phoneTypeInt)
            if (phoneCustomLabel != null) {
                phoneOp.withValue(ContactsContract.CommonDataKinds.Phone.LABEL, phoneCustomLabel)
            }
            ops.add(phoneOp.build())
            if (email.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                        )
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email)
                        .withValue(
                            ContactsContract.CommonDataKinds.Email.TYPE,
                            ContactsContract.CommonDataKinds.Email.TYPE_HOME,
                        )
                        .build()
                )
            }
            if (postalAddress.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE,
                        )
                        .withValue(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS, postalAddress)
                        .withValue(
                            ContactsContract.CommonDataKinds.StructuredPostal.TYPE,
                            ContactsContract.CommonDataKinds.StructuredPostal.TYPE_HOME,
                        )
                        .build()
                )
            }
            if (notes.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                        )
                        .withValue(ContactsContract.CommonDataKinds.Note.NOTE, notes)
                        .build()
                )
            }
            if (birthday.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                        )
                        .withValue(ContactsContract.CommonDataKinds.Event.START_DATE, birthday)
                        .withValue(
                            ContactsContract.CommonDataKinds.Event.TYPE,
                            ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY,
                        )
                        .build()
                )
            }
            if (anniversary.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                        )
                        .withValue(ContactsContract.CommonDataKinds.Event.START_DATE, anniversary)
                        .withValue(
                            ContactsContract.CommonDataKinds.Event.TYPE,
                            ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY,
                        )
                        .build()
                )
            }
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        }.getOrDefault(false)
    }

    private fun updateSystemContact(
        contactId: Long,
        name: String,
        phone: String,
        numberType: String = "Mobile",
        isFavorite: Boolean,
        email: String? = null,
        postalAddress: String? = null,
        notes: String? = null,
        birthday: String? = null,
        anniversary: String? = null,
        /** The number the edit form showed: the row holding it is the one the form edits. */
        originalPhone: String? = null,
    ): Boolean {
        val (phoneTypeInt, phoneCustomLabel) = mapPhoneTypeAndLabel(numberType)
        return runCatchingLogged {
            val contactUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            context.contentResolver.update(
                contactUri,
                ContentValues().apply {
                    put(ContactsContract.Contacts.STARRED, if (isFavorite) 1 else 0)
                },
                null,
                null,
            )
            updateSystemContactName(contactId, name)
            val phoneRows = context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data._ID,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.LABEL,
                    ContactsContract.Data.RAW_CONTACT_ID,
                ),
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(
                    contactId.toString(),
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                ),
                "${ContactsContract.Data.IS_PRIMARY} DESC, ${ContactsContract.Data._ID} ASC",
            )?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            PhoneRow(cursor.getLong(0), cursor.getString(1), cursor.getInt(2), cursor.getString(3)) to
                                cursor.getLong(4),
                        )
                    }
                }
            }.orEmpty()
            // Edit the row that holds the number the form showed (on the contact's own account, not a
            // WhatsApp copy). Never "the primary row": once another number is the contact's default,
            // that would overwrite the default number with this one.
            val shownNumber = originalPhone?.let(PhoneNumberNormalizer::sanitizeIncomingHandle).orEmpty()
            val shownRows = if (shownNumber.isEmpty()) {
                emptyList()
            } else {
                phoneRows.filter { (row, _) -> PhoneNumberNormalizer.sanitizeIncomingHandle(row.number) == shownNumber }
            }
            val primaryPhoneRow = if (shownRows.isNotEmpty()) {
                val editableRaw = editableRawContactId(contactId)
                (shownRows.firstOrNull { (_, rawId) -> rawId == editableRaw } ?: shownRows.first()).first
            } else {
                phoneRows.firstOrNull()?.first
            }
            val primaryPhoneDataId = primaryPhoneRow?.id
            val phoneUnchanged = primaryPhoneRow != null &&
                // Same number however it's written ("+91 98200 11223" vs "+919820011223").
                PhoneNumberNormalizer.sanitizeIncomingHandle(primaryPhoneRow.number) ==
                PhoneNumberNormalizer.sanitizeIncomingHandle(phone) &&
                primaryPhoneRow.type == phoneTypeInt &&
                (phoneCustomLabel == null || primaryPhoneRow.label == phoneCustomLabel)
            val phoneValues = ContentValues().apply {
                put(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                put(ContactsContract.CommonDataKinds.Phone.TYPE, phoneTypeInt)
                if (phoneCustomLabel != null) {
                    put(ContactsContract.CommonDataKinds.Phone.LABEL, phoneCustomLabel)
                } else {
                    putNull(ContactsContract.CommonDataKinds.Phone.LABEL)
                }
            }
            if (phoneUnchanged) {
                // Nothing to write: leave the row (and its sync state) alone.
            } else if (primaryPhoneDataId != null) {
                context.contentResolver.update(
                    ContactsContract.Data.CONTENT_URI,
                    phoneValues,
                    "${ContactsContract.Data._ID} = ?",
                    arrayOf(primaryPhoneDataId.toString()),
                )
            } else if (phone.isNotBlank()) {
                // No phone row yet: add one to the contact's main (editable) entry.
                editableRawContactId(contactId)?.let { rawId ->
                    context.contentResolver.insert(
                        ContactsContract.Data.CONTENT_URI,
                        ContentValues(phoneValues).apply {
                            put(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                            put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        },
                    )
                }
            }
            upsertSystemSingleDataRow(
                contactId = contactId,
                mimeType = ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                valueColumn = ContactsContract.CommonDataKinds.Email.ADDRESS,
                rawValue = email,
            ) {
                put(ContactsContract.CommonDataKinds.Email.TYPE, ContactsContract.CommonDataKinds.Email.TYPE_HOME)
            }
            upsertSystemSingleDataRow(
                contactId = contactId,
                mimeType = ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE,
                valueColumn = ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS,
                rawValue = postalAddress,
                // The street/city fields would otherwise still describe the old address.
                clearOnChange = POSTAL_COMPONENT_COLUMNS,
            ) {
                put(
                    ContactsContract.CommonDataKinds.StructuredPostal.TYPE,
                    ContactsContract.CommonDataKinds.StructuredPostal.TYPE_HOME,
                )
            }
            upsertSystemSingleDataRow(
                contactId = contactId,
                mimeType = ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                valueColumn = ContactsContract.CommonDataKinds.Note.NOTE,
                rawValue = notes,
            )
            upsertSystemEventDate(contactId, ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY, birthday)
            upsertSystemEventDate(contactId, ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY, anniversary)
            true
        }.getOrDefault(false)
    }

    private fun addExtraPhonesToSystemContact(
        contactId: Long,
        extraPhones: List<ContactPhone>,
    ): Boolean {
        if (extraPhones.isEmpty()) return true
        val rawContactId = editableRawContactId(contactId) ?: return false

        return runCatchingLogged {
            for (extra in extraPhones) {
                val (typeInt, customLabel) = mapPhoneTypeAndLabel(extra.label)
                val inserted = context.contentResolver.insert(
                    ContactsContract.Data.CONTENT_URI,
                    ContentValues().apply {
                        put(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                        put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        put(ContactsContract.CommonDataKinds.Phone.NUMBER, extra.number)
                        put(ContactsContract.CommonDataKinds.Phone.TYPE, typeInt)
                        if (customLabel != null) {
                            put(ContactsContract.CommonDataKinds.Phone.LABEL, customLabel)
                        }
                    },
                )
                if (inserted == null) return false
            }
            true
        }.getOrDefault(false)
    }

    private fun mapPhoneTypeAndLabel(rawLabel: String): Pair<Int, String?> {
        val trimmed = rawLabel.trim()
        return when (trimmed.lowercase(Locale.ROOT)) {
            "", "mobile" -> ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE to null
            "work" -> ContactsContract.CommonDataKinds.Phone.TYPE_WORK to null
            "home" -> ContactsContract.CommonDataKinds.Phone.TYPE_HOME to null
            "main" -> ContactsContract.CommonDataKinds.Phone.TYPE_MAIN to null
            else -> ContactsContract.CommonDataKinds.Phone.TYPE_CUSTOM to trimmed
        }
    }

    private data class PhoneRow(val id: Long, val number: String?, val type: Int, val label: String?)

    /**
     * The entry of a contact that MyPhone edits: the Google one first, then a phone-only one, never
     * a messaging app's copy (WhatsApp, Telegram... rewrite those on their next sync).
     */
    private fun editableRawContactId(contactId: Long): Long? = runCatchingLogged {
        val candidates = context.contentResolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_TYPE),
            "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
            arrayOf(contactId.toString()),
            "${ContactsContract.RawContacts._ID} ASC",
        )?.use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0) to c.getString(1)) }
        }.orEmpty()
        ContactPhotoWriter.pickRawContact(candidates)
    }.getOrNull()

    /** Renames the contact on its editable entry only, and only when the name actually changed. */
    private fun updateSystemContactName(contactId: Long, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val rawId = editableRawContactId(contactId) ?: return
        val nameMime = ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
        val row = runCatchingLogged {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID, ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME),
                "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(rawId.toString(), nameMime),
                "${ContactsContract.Data._ID} ASC",
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) to c.getString(1) else null }
        }.getOrNull()
        if (row != null && row.second?.trim() == clean) return
        val values = ContentValues().apply {
            put(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, clean)
            // Android rebuilds first/last name from the new display name; stale parts would
            // otherwise keep showing the old name in other contacts apps.
            NAME_COMPONENT_COLUMNS.forEach { putNull(it) }
        }
        runCatchingLogged {
            if (row != null) {
                context.contentResolver.update(
                    ContactsContract.Data.CONTENT_URI,
                    values,
                    "${ContactsContract.Data._ID} = ?",
                    arrayOf(row.first.toString()),
                )
            } else {
                context.contentResolver.insert(
                    ContactsContract.Data.CONTENT_URI,
                    values.apply {
                        put(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                        put(ContactsContract.Data.MIMETYPE, nameMime)
                    },
                )
            }
        }
    }

    /**
     * Writes the one email / note / address the editor showed (the contact's first such row): the
     * contact's other emails, notes and addresses, and its other linked entries, are left alone. An
     * empty value removes just that row; an unchanged value writes nothing.
     */
    private fun upsertSystemSingleDataRow(
        contactId: Long,
        mimeType: String,
        valueColumn: String,
        rawValue: String?,
        clearOnChange: List<String> = emptyList(),
        extraInsertValues: (ContentValues.() -> Unit)? = null,
    ) {
        if (rawValue == null) return
        val clean = rawValue.trim()
        val existing = runCatchingLogged {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID, valueColumn),
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(contactId.toString(), mimeType),
                "${ContactsContract.Data._ID} ASC",
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) to c.getString(1) else null }
        }.getOrNull()

        if (existing != null) {
            val (rowId, current) = existing
            if (current?.trim().orEmpty() == clean) return
            val byId = "${ContactsContract.Data._ID} = ?"
            val idArgs = arrayOf(rowId.toString())
            runCatchingLogged {
                if (clean.isEmpty()) {
                    context.contentResolver.delete(ContactsContract.Data.CONTENT_URI, byId, idArgs)
                } else {
                    context.contentResolver.update(
                        ContactsContract.Data.CONTENT_URI,
                        ContentValues().apply {
                            put(valueColumn, clean)
                            clearOnChange.forEach { putNull(it) }
                        },
                        byId,
                        idArgs,
                    )
                }
            }
            return
        }
        if (clean.isEmpty()) return
        val rawContactId = editableRawContactId(contactId) ?: return
        runCatchingLogged {
            context.contentResolver.insert(
                ContactsContract.Data.CONTENT_URI,
                ContentValues().apply {
                    put(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                    put(ContactsContract.Data.MIMETYPE, mimeType)
                    put(valueColumn, clean)
                    extraInsertValues?.invoke(this)
                },
            )
        }
    }

    private fun upsertSystemEventDate(
        contactId: Long,
        eventType: Int,
        rawDate: String?,
    ) {
        val clean = rawDate?.trim().orEmpty()
        val where = "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.Event.TYPE} = ?"
        val args = arrayOf(
            contactId.toString(),
            ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
            eventType.toString(),
        )
        if (clean.isEmpty()) {
            runCatchingLogged { context.contentResolver.delete(ContactsContract.Data.CONTENT_URI, where, args) }
            return
        }
        val updatedRows = runCatchingLogged {
            context.contentResolver.update(
                ContactsContract.Data.CONTENT_URI,
                ContentValues().apply {
                    put(ContactsContract.CommonDataKinds.Event.START_DATE, clean)
                },
                where,
                args,
            )
        }.getOrDefault(0)
        if (updatedRows > 0) return

        val rawContactId = editableRawContactId(contactId) ?: return

        runCatchingLogged {
            context.contentResolver.insert(
                ContactsContract.Data.CONTENT_URI,
                ContentValues().apply {
                    put(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                    put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE)
                    put(ContactsContract.CommonDataKinds.Event.START_DATE, clean)
                    put(ContactsContract.CommonDataKinds.Event.TYPE, eventType)
                },
            )
        }
    }

    private fun readLocalContacts(
        nowMillis: Long = nowProvider(),
        includeExpired: Boolean = false,
    ): List<PhoneContact> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<PhoneContact>()
        db.rawQuery(
            """
            SELECT id, display_name, phone_number, number_type, is_favorite, email, notes, expires_at_millis, postal_address, birthday, anniversary
            FROM ${AppDatabaseHelper.TABLE_LOCAL_CONTACTS}
            ORDER BY display_name COLLATE NOCASE ASC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val expiresAt = if (cursor.isNull(7)) null else cursor.getLong(7)
                if (!includeExpired && expiresAt != null && expiresAt <= nowMillis) {
                    continue
                }
                val address = if (cursor.isNull(8)) null else cursor.getString(8)?.trim()?.takeIf { it.isNotEmpty() }
                val birthday = if (cursor.isNull(9)) null else cursor.getString(9)?.trim()?.takeIf { it.isNotEmpty() }
                val anniversary = if (cursor.isNull(10)) null else cursor.getString(10)?.trim()?.takeIf { it.isNotEmpty() }
                list.add(
                    PhoneContact(
                        id = -id, // Negative ID space prevents collisions with ContactsContract IDs
                        displayName = cursor.getString(1),
                        phones = listOf(
                            ContactPhone(
                                number = cursor.getString(2),
                                label = cursor.getString(3) ?: "Mobile",
                            )
                        ),
                        isFavorite = cursor.getInt(4) != 0,
                        email = cursor.getString(5) ?: "",
                        notes = cursor.getString(6) ?: "",
                        isLocalOnly = true,
                        expiresAtMillis = expiresAt,
                        postalAddress = address,
                        birthday = birthday,
                        anniversary = anniversary,
                    )
                )
            }
        }
        return list
    }

    private class MutableContactBuilder(
        val id: Long,
        val displayName: String,
        val isFavorite: Boolean,
        val photoUri: String?,
        val lookupKey: String?,
        val phones: MutableList<ContactPhone> = mutableListOf(),
        var email: String = "",
        var notes: String = "",
        var postalAddress: String? = null,
        var birthday: String? = null,
        var anniversary: String? = null,
        val nicknames: MutableList<String> = mutableListOf(),
    ) {
        fun build() = PhoneContact(
            id = id,
            displayName = displayName,
            phones = phones.toList(),
            isFavorite = isFavorite,
            photoUri = photoUri,
            lookupKey = lookupKey,
            email = email,
            notes = notes,
            isLocalOnly = false,
            postalAddress = postalAddress,
            birthday = birthday,
            anniversary = anniversary,
            nicknames = nicknames.toList(),
        )
    }

    companion object {
        private val NAME_COMPONENT_COLUMNS = listOf(
            ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME,
            ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME,
            ContactsContract.CommonDataKinds.StructuredName.MIDDLE_NAME,
            ContactsContract.CommonDataKinds.StructuredName.PREFIX,
            ContactsContract.CommonDataKinds.StructuredName.SUFFIX,
            ContactsContract.CommonDataKinds.StructuredName.PHONETIC_GIVEN_NAME,
            ContactsContract.CommonDataKinds.StructuredName.PHONETIC_FAMILY_NAME,
            ContactsContract.CommonDataKinds.StructuredName.PHONETIC_MIDDLE_NAME,
        )
        private val POSTAL_COMPONENT_COLUMNS = listOf(
            ContactsContract.CommonDataKinds.StructuredPostal.STREET,
            ContactsContract.CommonDataKinds.StructuredPostal.POBOX,
            ContactsContract.CommonDataKinds.StructuredPostal.NEIGHBORHOOD,
            ContactsContract.CommonDataKinds.StructuredPostal.CITY,
            ContactsContract.CommonDataKinds.StructuredPostal.REGION,
            ContactsContract.CommonDataKinds.StructuredPostal.POSTCODE,
            ContactsContract.CommonDataKinds.StructuredPostal.COUNTRY,
        )
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
        const val DEVICE_ONLY_ACCOUNT_SENTINEL = "__DEVICE_LOCAL__"

        private val READ_ONLY_ACCOUNT_TYPES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.thoughtcrime.securesms",
            "com.viber.voip",
            "com.skype.raider",
            "com.facebook.orca",
            "com.facebook.auth.login",
            "com.snapchat.android",
            "com.linkedin.android",
        )

        fun isReadOnlyThirdPartyAccountType(accountType: String): Boolean =
            accountType.trim().lowercase(Locale.ROOT) in READ_ONLY_ACCOUNT_TYPES

        /** SIM-card contact accounts (Samsung, MediaTek, Oppo/OnePlus, AOSP...). */
        fun isSimAccountType(accountType: String): Boolean {
            val type = accountType.trim().lowercase(Locale.ROOT)
            return type.contains(".sim") || type.contains("usim") || type.contains("sim_account") ||
                type.contains("simaccount") || type == "sim"
        }

        /** Phone makers' on-device contact accounts (shown as "Phone" instead of e.g. vnd.sec.contact.phone). */
        fun isDeviceLocalAccountType(accountType: String): Boolean {
            val type = accountType.trim().lowercase(Locale.ROOT)
            return type == "vnd.sec.contact.phone" || type.contains("localphone") ||
                type.contains("local") || type.endsWith(".phone") || type.endsWith(".device")
        }
    }
}
