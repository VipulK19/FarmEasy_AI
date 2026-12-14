package com.example.farmeasy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.farmeasy.domain.model.LoanInformation
import com.example.farmeasy.data.repository.FarmerCatalog
import com.example.farmeasy.feature.schemes.SchemeUiEvent
import com.example.farmeasy.feature.schemes.SchemesScreen
import com.example.farmeasy.feature.schemes.LoansScreen
import com.example.farmeasy.feature.schemes.SchemeUiState
import com.example.farmeasy.ui.components.WrappingCardRow
import org.junit.Rule
import org.junit.Test

class CardLayoutTest {
    @get:Rule val ui = createComposeRule()

    @Test fun findDairyFinance() {
        ui.setContent { LoansScreen(SchemeUiState(loans = FarmerCatalog.loans)) {} }
        ui.onNode(hasSetTextAction()).performTextInput("mini dairy")
        ui.onNodeWithText("Mini dairy unit loan").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Digital tractor loan").assertDoesNotExist()
    }

    @Test fun checkReliefStepsWithoutOpeningExternalSites() {
        val relief = FarmerCatalog.schemes.first { it.id == "scheme_mh_relief" }
        ui.setContent {
            var state by remember { mutableStateOf(SchemeUiState(schemes = FarmerCatalog.schemes)) }
            SchemesScreen(state, {
                if (it is SchemeUiEvent.SchemeSelected) state = state.copy(selectedScheme = it.scheme)
            }, {})
        }
        ui.onNodeWithText(relief.title).performClick()
        ui.onNodeWithText(relief.applicationSteps).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Official source").assertIsDisplayed()
    }

    @Test fun longLoanTermsHaveTheirOwnLineAtLargeFontSize() {
        val loan = LoanInformation("1", "State Bank of India (SBI)", "Kisan Credit Card (KCC) Crop Loan",
            "Annual rate with additional terms for eligible borrowers who repay promptly",
            "See bank terms", "See bank terms", "See bank terms", "")
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                Box(Modifier.width(320.dp)) {
                    LoansScreen(SchemeUiState(loans = listOf(loan))) {}
                }
            }
        }
        val rate = ui.onNodeWithText(loan.interestRate).performScrollTo().assertIsDisplayed()
        val bounds = rate.getUnclippedBoundsInRoot()
        check(bounds.right - bounds.left > 190.dp)
        check(ui.onNodeWithText(loan.schemeName).getUnclippedBoundsInRoot().bottom < bounds.top)
        ui.onNodeWithText("View bank details").performScrollTo().assertIsDisplayed()
    }

    @Test fun longLabelsWrapAndShortPairsStayTogether() {
        val title = "Soil assessment for sugarcane"
        val score = "85/100 Index"
        var showLongTitle by androidx.compose.runtime.mutableStateOf(true)
        ui.setContent {
            Box(Modifier.width(220.dp)) {
                WrappingCardRow {
                    Text(if (showLongTitle) title else "Crop")
                    Text(score)
                }
            }
        }
        fun bounds(label: String) = ui.onNodeWithText(label).getUnclippedBoundsInRoot()
        check(bounds(title).bottom < bounds(score).top)
        ui.runOnIdle { showLongTitle = false }
        check(bounds("Crop").top == bounds(score).top)
    }
}
