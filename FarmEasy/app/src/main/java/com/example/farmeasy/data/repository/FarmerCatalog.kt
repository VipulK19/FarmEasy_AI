package com.example.farmeasy.data.repository

import com.example.farmeasy.domain.model.LoanInformation
import com.example.farmeasy.domain.model.Scheme

/** Offline directory. Review each source before changing its review date or access guidance. */
internal object FarmerCatalog {
    const val reviewed = "14 Dec 2026"

    val schemes = listOf(
        Scheme(
            id = "scheme_mh_relief",
            title = "Maharashtra crop loan relief 2026",
            ministry = "Maharashtra • Cooperation Department",
            category = "Loan relief",
            access = "Check existing loan status",
            benefitSummary = "Punyashlok Ahilyadevi Holkar Shetkari Karjmukti Yojana covers qualifying overdue crop loans. This is debt relief, not fresh credit.",
            eligibility = "Maharashtra borrowers whose loan dates, arrears and account type meet the state order. Exclusions apply.",
            applicationSteps = "Ask the lending branch to check your account against the beneficiary list and explain any mismatch. Keep making payments until the bank confirms relief.",
            officialUrl = "https://sahakarayukta.maharashtra.gov.in/site/upload/documents/Punyashlok%20Ahilyadevi%20Holkar%20Shetkari%20Karjmukti%20Yojana%202026.pdf",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf("Crop loan statement", "Loan account number")
        ),
        Scheme(
            id = "scheme_cotton",
            title = "Mission for Cotton Productivity (Kapas Kanti)",
            ministry = "Ministry of Agriculture & Farmers Welfare",
            category = "Cotton",
            access = "Approved in 2026 • Selected districts",
            benefitSummary = "Training and demonstrations on cotton varieties, planting density and crop management in participating districts.",
            eligibility = "Cotton growers in selected areas. Local activities vary.",
            applicationSteps = "Ask your nearest Krishi Vigyan Kendra (KVK) or agriculture office about the next cotton demonstration. There is no guaranteed cash payment.",
            officialUrl = "https://www.pib.gov.in/PressReleasePage.aspx?PRID=2258120&lang=1&reg=48",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf("Village and cotton area")
        ),
        Scheme(
            id = "scheme_vistaar",
            title = "Bharat VISTAAR • Farm advice by phone",
            ministry = "Ministry of Agriculture & Farmers Welfare",
            category = "Farmer helpline",
            access = "Launched in 2026 • Call 155261",
            benefitSummary = "Ask about crop care, weather and government support from a basic phone.",
            eligibility = "Farmers seeking advice. Language and service coverage may vary.",
            applicationSteps = "Dial 155261, follow the language prompts and ask about your crop. Never share a bank PIN or OTP.",
            officialUrl = "https://www.pib.gov.in/PressReleasePage.aspx?PRID=2229256&lang=3&reg=3",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf()
        ),
        Scheme(
            id = "scheme_pulses",
            title = "Mission for Aatmanirbharta in Pulses",
            ministry = "Ministry of Agriculture & Farmers Welfare",
            category = "Pulses",
            access = "Check local registration dates",
            benefitSummary = "Support for improved seeds and cultivation. Registered growers can check procurement for tur, urad and masoor.",
            eligibility = "Participating growers must meet local crop and procurement requirements.",
            applicationSteps = "Ask the agriculture office about seed distribution. Check NAFED or NCCF registration, dates and quality requirements before bringing produce.",
            officialUrl = "https://www.pib.gov.in/PressReleasePage.aspx?PRID=2321892&lang=1&reg=3",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf("Crop and area details", "Farmer registration details, if available")
        ),
        Scheme(
            id = "scheme_dhan",
            title = "PM Dhan-Dhaanya Krishi Yojana",
            ministry = "Ministry of Agriculture & Farmers Welfare",
            category = "District support",
            access = "100 selected districts",
            benefitSummary = "Local projects bring together irrigation, storage, crop diversification and farm credit support.",
            eligibility = "Available activities depend on the district plan and the individual programme.",
            applicationSteps = "Ask your district agriculture office whether your district is covered and which activities are accepting farmers.",
            officialUrl = "https://www.pib.gov.in/PressReleaseIframePage.aspx?PRID=2321731&lang=2&reg=48",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf("Village and district")
        ),
        Scheme(
            id = "scheme_solar",
            title = "Magel Tyala Saur Krushi Pump Yojana",
            ministry = "Maharashtra • MSEDCL",
            category = "Solar pump",
            access = "Check district availability",
            benefitSummary = "Off-grid solar pumps for farm irrigation. Check your contribution and the available pump size before paying.",
            eligibility = "Maharashtra farmers who meet the water source and electricity connection rules.",
            applicationSteps = "Use MSEDCL’s beneficiary services to check registration or track an existing application. Confirm site eligibility first.",
            officialUrl = "https://offgridmtsup.mahadiscom.in/AGSolarPumpMTS/",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf("Land record", "Water source details")
        ),
        Scheme(
            id = "scheme_smam",
            title = "Farm machinery support (SMAM)",
            ministry = "Maharashtra • MahaDBT Farmer",
            category = "Machinery subsidy",
            access = "Check the application window",
            benefitSummary = "Check assistance for eligible farm implements and equipment before buying.",
            eligibility = "Maharashtra applicants who meet the selected equipment rules.",
            applicationSteps = "Sign in to MahaDBT and check Farm Mechanization. Confirm selection and approval requirements before ordering equipment.",
            officialUrl = "https://mahadbt.maharashtra.gov.in/Farmer/AgriLogin/AgriLogin",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf("Farmer ID", "Equipment quotation")
        ),
        Scheme(
            id = "scheme_pmksy",
            title = "Per Drop More Crop • Drip and sprinkler irrigation",
            ministry = "Maharashtra • MahaDBT Farmer",
            category = "Micro irrigation",
            access = "Check the application window",
            benefitSummary = "Check support for a drip or sprinkler system on your plot.",
            eligibility = "Maharashtra growers who meet plot, water and component requirements.",
            applicationSteps = "Check the micro-irrigation component on MahaDBT. Confirm eligible costs and approval before installing anything.",
            officialUrl = "https://mahadbt.maharashtra.gov.in/Farmer/AgriLogin/AgriLogin",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf("Farmer ID", "Plot and water source details")
        ),
        Scheme(
            id = "scheme_pm_kisan",
            title = "Pradhan Mantri Kisan Samman Nidhi (PM-KISAN)",
            ministry = "Ministry of Agriculture & Farmers Welfare",
            category = "Income support",
            access = "Registration and status portal",
            benefitSummary = "₹6,000 a year in three instalments for eligible farmer families.",
            eligibility = "Landholding farmer families with cultivable land, subject to the scheme’s exclusions.",
            applicationSteps = "Use New Farmer Registration or Know Your Status. Complete e-KYC and check bank and land record details.",
            officialUrl = "https://www.pmkisan.gov.in/",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf("Aadhaar", "Bank and land records")
        ),
        Scheme(
            id = "scheme_pmfby",
            title = "Pradhan Mantri Fasal Bima Yojana (PMFBY)",
            ministry = "Ministry of Agriculture & Farmers Welfare",
            category = "Crop insurance",
            access = "Check season and district deadline",
            benefitSummary = "Crop insurance for notified crops and areas. Premiums and deadlines vary by season.",
            eligibility = "Farmers growing a notified crop in a covered area, subject to state rules.",
            applicationSteps = "Check your season and district in the premium calculator. Use Farmer Corner before the local cutoff. For crop loss or help call 14447.",
            officialUrl = "https://pmfby.gov.in/",
            lastVerifiedDate = reviewed,
            requiredDocuments = listOf("Crop and cultivation records", "Bank details")
        )
    )

    val loans = listOf(
        LoanInformation(
            id = "loan_kcc",
            bankName = "State Bank of India (SBI)",
            schemeName = "Kisan Credit Card (KCC) • Agricultural cash credit (ACC)",
            interestRate = "Ask about the current crop rate and any incentive for timely repayment.",
            maximumAmount = "Based on crops, acreage and the district financing scale.",
            tenure = "5 years with annual review. Repayment follows the crop and marketing cycle.",
            eligibilityCriteria = "Owner cultivators, tenants, oral lessees and sharecroppers can enquire.",
            officialUrl = "https://sbi.bank.in/web/agri-rural/agriculture-banking/crop-loan/kisan-credit-card"
        ),
        LoanInformation(
            id = "loan_livestock",
            bankName = "Bank of Baroda",
            schemeName = "Animal Husbandry and Fisheries KCC",
            interestRate = "Ask for separate rates for working capital and term loans.",
            maximumAmount = "₹3,000 to ₹10 lakh under the standard scheme. Larger projects require separate review.",
            tenure = "Card valid up to 5 years with annual review. Renew cash credit annually.",
            eligibilityCriteria = "Eligible dairy, poultry, livestock or fish farmers. Ask about shed or pond requirements.",
            officialUrl = "https://bankofbaroda.bank.in/business-banking/rural-and-agri/loans-and-advances/baroda-animal-husbandry-and-fisheries-kisan-credit-card-scheme"
        ),
        LoanInformation(
            id = "loan_dairy",
            bankName = "Bank of Baroda",
            schemeName = "Mini dairy unit loan",
            interestRate = "Request a quote based on the number of animals and your contribution.",
            maximumAmount = "Based on the state NABARD cost per animal for 2 to 10 milch animals.",
            tenure = "Up to 5 years, including the initial 3-month grace period.",
            eligibilityCriteria = "Individuals aged 21 to 65 and eligible group members starting a small dairy unit.",
            officialUrl = "https://bankofbaroda.bank.in/business-banking/rural-and-agri/loans-and-advances/scheme-for-financing-mini-dairy-units"
        ),
        LoanInformation(
            id = "loan_tractor",
            bankName = "Bank of Baroda",
            schemeName = "Digital tractor loan",
            interestRate = "Check the offered rate and total fees before accepting online.",
            maximumAmount = "Based on your eligibility and the tractor quotation.",
            tenure = "12 to 72 months.",
            eligibilityCriteria = "Farmers with or without land ownership can check eligibility.",
            officialUrl = "https://bankofbaroda.bank.in/loans/digital-loans/agriculture/digital-tractor-loan"
        ),
        LoanInformation(
            id = "loan_sbi_tractor",
            bankName = "State Bank of India (SBI)",
            schemeName = "New Tractor Loan Scheme",
            interestRate = "Ask for a written quote with and without additional security.",
            maximumAmount = "₹2 lakh to ₹25 lakh. Plan for a 25% contribution.",
            tenure = "Up to 5 years with half-yearly instalments.",
            eligibilityCriteria = "Individual farmers with at least 2 acres, subject to the bank’s credit checks.",
            officialUrl = "https://sbi.bank.in/web/agri-rural/agriculture-banking/farm-mechanization-loan/tractor-loan/new-tractor-loan-scheme"
        )
    )
}
