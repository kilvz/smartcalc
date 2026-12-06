package com.smarcalc.not

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import com.smarcalc.not.data.Store
import com.smarcalc.not.databinding.ActivitySettingsBinding
import com.smarcalc.not.util.Nav
import com.smarcalc.not.util.Dialogs
import com.smarcalc.not.util.Fmt
import com.smarcalc.not.util.Ui

class SettingsActivity : BaseActivity() {

    private lateinit var b: ActivitySettingsBinding


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        Store.init(this)
        Ui.applyChat(this, b.root)

        b.btnBack.setOnClickListener { Nav.close(this) }
        b.btnBarBack.setOnClickListener { Nav.close(this) }
        b.btnBarSearch.setOnClickListener { Nav.open(this, Intent(this, SearchActivity::class.java)) }
        b.btnBarShare.setOnClickListener { b.btnProfileShare.performClick() }
        b.btnBarEdit.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "profil")) }
        b.scrollSettings.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            val threshold = 170 * resources.displayMetrics.density
            b.slimBar.alpha = (scrollY / threshold).coerceIn(0f, 1f)
        }
        refreshProfileHeader()
        b.btnProfileSearch.setOnClickListener { Nav.open(this, Intent(this, SearchActivity::class.java)) }
        b.btnProfileShare.setOnClickListener {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "Hubungi saya di SmartCalc: ${b.tvHandle.text} · https://samrtcalc.alwaysdata.net/")
            }
            startActivity(Intent.createChooser(send, "Bagikan profil"))
        }
        b.btnProfileEdit.setOnClickListener {
            Nav.open(this, SubSettingsActivity.intent(this, "profil"))
        }
        b.avatarProfile.setOnClickListener {
            Nav.open(this, SubSettingsActivity.intent(this, "profil"))
        }
        b.btnAvatarPlus.setOnClickListener {
            Nav.open(this, SubSettingsActivity.intent(this, "profil"))
        }
        b.rowAccount.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "akun")) }
        b.rowTheme.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "tema")) }
        b.rowChats.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "chat")) }
        b.rowPrivacy.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "privasi")) }
        b.rowNotif.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "notif")) }
        b.rowLists.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "lists")) }
        b.rowStorage.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "storage")) }
        b.rowAccessibility.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "aksesibilitas")) }
        b.rowBahasa.setOnClickListener { Nav.open(this, SubSettingsActivity.intent(this, "bahasa")) }
        b.rowHelp.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/kilvz/smartcalc/issues")))
        }
        b.rowInvite.setOnClickListener {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "Ngobrol di SmartCalc: ${b.tvHandle.text} · https://samrtcalc.alwaysdata.net/")
            }
            startActivity(Intent.createChooser(send, "Undang teman"))
        }
    }

    override fun onResume() {
        super.onResume()
        refreshProfileHeader()
    }

    private fun refreshProfileHeader() {
        val name = Store.userName.ifBlank { Store.phone }
        b.tvProfileName.text = name.ifBlank { "Pengguna" }
        b.avatarProfile.text = Fmt.initial(name.ifBlank { "S" })
        val myPhoto = Ui.avatarDrawable(this, Store.profileFor(Store.phone).photo)
        if (myPhoto != null) {
            b.avatarProfile.background = myPhoto
            b.avatarProfile.text = ""
        } else {
            b.avatarProfile.background = resources.getDrawable(R.drawable.bg_avatar, theme)
        }
        val handleBase = Store.userName.ifBlank { Store.phone }
            .lowercase().filter { it.isLetterOrDigit() }
        b.tvHandle.text = "@" + handleBase.ifBlank { "smartcalc" }
        val about = Store.profileFor(Store.phone).about.trim()
        if (about.isBlank()) {
            b.tvBubble.visibility = View.GONE
        } else {
            b.tvBubble.visibility = View.VISIBLE
            b.tvBubble.text = about
        }
        b.tvBarName.text = name
        b.tvLanguageSub.text = when {
            Store.appLanguage == "en" -> "English"
            Store.appLanguage == "id" -> "Bahasa Indonesia"
            Store.resolvedLanguage() == "en" -> "English (device's language)"
            else -> "Bahasa Indonesia (bahasa perangkat)"
        }
    }

}
