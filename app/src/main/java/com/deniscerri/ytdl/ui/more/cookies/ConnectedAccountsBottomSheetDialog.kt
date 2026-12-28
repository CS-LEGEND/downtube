package com.deniscerri.ytdl.ui.more.cookies

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.util.simple.AccountConnectionManager
import com.deniscerri.ytdl.util.simple.SupportedAccountProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.elevation.SurfaceColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Material 3 bottom sheet for managing connected accounts (YouTube primary + Instagram, TikTok, Facebook).
 * Launches [AccountSignInActivity] for 1-tap sign-in/refresh and coordinates clean sign-out via [AccountConnectionManager].
 */
class ConnectedAccountsBottomSheetDialog(
    private val onStatusChanged: (() -> Unit)? = null
) : BottomSheetDialogFragment() {

    private lateinit var connectionManager: AccountConnectionManager
    private lateinit var rootView: View
    private lateinit var primaryContainer: LinearLayout
    private lateinit var otherContainer: LinearLayout

    private val signInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            refreshCards()
            onStatusChanged?.invoke()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connectionManager = AccountConnectionManager(requireContext())
    }

    @SuppressLint("RestrictedApi", "InflateParams")
    override fun setupDialog(dialog: Dialog, style: Int) {
        super.setupDialog(dialog, style)
        rootView = LayoutInflater.from(requireContext())
            .inflate(R.layout.connected_accounts_bottom_sheet, null)
        dialog.setContentView(rootView)
        dialog.window?.navigationBarColor = SurfaceColors.SURFACE_1.getColor(requireActivity())

        dialog.setOnShowListener {
            val parent = rootView.parent as? View ?: return@setOnShowListener
            BottomSheetBehavior.from(parent).apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }

        primaryContainer = rootView.findViewById(R.id.connected_accounts_primary_container)
        otherContainer = rootView.findViewById(R.id.connected_accounts_other_container)
        refreshCards()
    }

    private fun refreshCards() {
        lifecycleScope.launch {
            val statuses = withContext(Dispatchers.IO) {
                connectionManager.getAllStatuses()
            }
            if (!isAdded) return@launch
            primaryContainer.removeAllViews()
            otherContainer.removeAllViews()

            statuses.forEach { status ->
                val targetContainer = if (status.provider == SupportedAccountProvider.YOUTUBE) {
                    primaryContainer
                } else {
                    otherContainer
                }
                targetContainer.addView(buildCardView(targetContainer, status))
            }
        }
    }

    private fun buildCardView(
        parent: LinearLayout,
        status: AccountConnectionManager.AccountStatus
    ): View {
        val card = LayoutInflater.from(requireContext())
            .inflate(R.layout.connected_account_card, parent, false)

        val iconView = card.findViewById<ImageView>(R.id.account_card_icon)
        val nameView = card.findViewById<TextView>(R.id.account_card_name)
        val dateView = card.findViewById<TextView>(R.id.account_card_date)
        val statusPill = card.findViewById<TextView>(R.id.account_card_status_pill)
        val descView = card.findViewById<TextView>(R.id.account_card_description)
        val signInBtn = card.findViewById<MaterialButton>(R.id.account_card_signin_btn)
        val refreshBtn = card.findViewById<MaterialButton>(R.id.account_card_refresh_btn)
        val signOutBtn = card.findViewById<MaterialButton>(R.id.account_card_signout_btn)

        iconView.setImageResource(
            if (status.provider == SupportedAccountProvider.YOUTUBE) {
                R.drawable.ic_video
            } else {
                R.drawable.baseline_person_24
            }
        )
        nameView.text = status.provider.displayName

        if (status.provider == SupportedAccountProvider.YOUTUBE) {
            descView.text = getString(R.string.connected_accounts_youtube_desc)
            descView.isVisible = true
        }

        val colorPrimaryContainer = MaterialColors.getColor(
            rootView,
            com.google.android.material.R.attr.colorPrimaryContainer
        )
        val colorOnPrimaryContainer = MaterialColors.getColor(
            rootView,
            com.google.android.material.R.attr.colorOnPrimaryContainer
        )
        val colorSurfaceContainerHighest = MaterialColors.getColor(
            rootView,
            com.google.android.material.R.attr.colorSurfaceContainerHighest
        )
        val colorOnSurfaceVariant = MaterialColors.getColor(
            rootView,
            com.google.android.material.R.attr.colorOnSurfaceVariant
        )
        val colorErrorContainer = MaterialColors.getColor(
            rootView,
            com.google.android.material.R.attr.colorErrorContainer
        )
        val colorOnErrorContainer = MaterialColors.getColor(
            rootView,
            com.google.android.material.R.attr.colorOnErrorContainer
        )

        when (status.state) {
            AccountConnectionManager.ConnectionState.CONNECTED -> {
                statusPill.text = getString(R.string.account_status_connected)
                statusPill.backgroundTintList = ColorStateList.valueOf(colorPrimaryContainer)
                statusPill.setTextColor(colorOnPrimaryContainer)
                if (status.connectedAtEpochMs > 0L) {
                    val formattedDate = DateFormat.getDateInstance(DateFormat.MEDIUM)
                        .format(Date(status.connectedAtEpochMs))
                    dateView.text = getString(R.string.account_connected_since, formattedDate)
                    dateView.isVisible = true
                }
                signInBtn.isVisible = false
                refreshBtn.isVisible = true
                signOutBtn.isVisible = true
            }
            AccountConnectionManager.ConnectionState.NEEDS_REFRESH -> {
                statusPill.text = getString(R.string.account_status_needs_refresh)
                statusPill.backgroundTintList = ColorStateList.valueOf(colorErrorContainer)
                statusPill.setTextColor(colorOnErrorContainer)
                signInBtn.isVisible = false
                refreshBtn.isVisible = true
                signOutBtn.isVisible = true
            }
            AccountConnectionManager.ConnectionState.NOT_CONNECTED -> {
                statusPill.text = getString(R.string.account_status_not_connected)
                statusPill.backgroundTintList = ColorStateList.valueOf(colorSurfaceContainerHighest)
                statusPill.setTextColor(colorOnSurfaceVariant)
                signInBtn.isVisible = true
                refreshBtn.isVisible = false
                signOutBtn.isVisible = false
            }
        }

        val launchSignIn = View.OnClickListener {
            signInLauncher.launch(AccountSignInActivity.createIntent(requireContext(), status.provider))
        }
        signInBtn.setOnClickListener(launchSignIn)
        refreshBtn.setOnClickListener(launchSignIn)

        signOutBtn.setOnClickListener {
            confirmSignOut(status.provider)
        }

        return card
    }

    private fun confirmSignOut(provider: SupportedAccountProvider) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.account_signout_confirm_title, provider.displayName))
            .setMessage(getString(R.string.account_signout_confirm_message, provider.displayName))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.account_action_sign_out) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        connectionManager.signOut(provider)
                    }
                    if (!isAdded) return@launch
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.account_signed_out_toast, provider.displayName),
                        Toast.LENGTH_SHORT
                    ).show()
                    refreshCards()
                    onStatusChanged?.invoke()
                }
            }
            .show()
    }

    override fun onDismiss(dialog: DialogInterface) {
        onStatusChanged?.invoke()
        super.onDismiss(dialog)
    }

    companion object {
        const val TAG = "ConnectedAccountsBottomSheetDialog"
    }
}
