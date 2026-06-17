package com.nandbox.extension;

import com.nandbox.bots.api.Nandbox;
import com.nandbox.bots.api.NandboxClient;
import com.nandbox.bots.api.data.*;
import com.nandbox.bots.api.inmessages.*;
import com.nandbox.bots.api.outmessages.*;
import com.nandbox.bots.api.util.*;
import com.nandbox.bots.api.test.*;

import com.nandbox.extension.ExtensionAdapter;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Properties;
import java.util.Locale;

import net.minidev.json.*;

public class ExtensionCustomLogic extends ExtensionAdapter {
    private Nandbox.Api api;

    private static final String MENU_ID = "equipmentFinanceCalculator";

    private static final String CB_EQUIPMENT_COST = "equipmentCost";
    private static final String CB_DOWN_PAYMENT = "downPayment";
    private static final String CB_ANNUAL_RATE = "annualRate";
    private static final String CB_TERM_MONTHS = "termMonths";
    private static final String CB_MONTHLY_PAYMENT = "monthlyPayment";
    private static final String CB_RESIDUAL_VALUE = "residualValue";

    private static final String CB_CALCULATE = "calculate";
    private static final String CB_RESET = "reset";

    private static final String CB_MISSING = "missing";
    private static final String CB_TOTAL_INTEREST = "totalInterest";
    private static final String CB_AVG_INTEREST = "avgInterest";
    private static final String CB_TOTAL_COST = "totalCost";

    public static void main(String[] args) throws Exception {
        String TOKEN = "";
        Properties properties = new Properties();
        FileInputStream input = null;

        try {
            input = new FileInputStream("config.properties");
            properties.load(input);
            TOKEN = properties.getProperty("Token");
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            if (input != null) {
                try {
                    input.close();
                } catch (IOException e) {
                }
            }
        }

        NandboxClient client = NandboxClient.get();
        client.connect(TOKEN, new ExtensionCustomLogic());
    }

    @Override
    public void onConnect(Nandbox.Api api) {
        this.api = api;
    }

    public void onMenuCallBack(MenuCallback menuCallback) {
        if (menuCallback == null) {
            return;
        }

        String cb = getCallback(menuCallback);
        String userId = getUserId(menuCallback);
        String appId = getAppId(menuCallback);

        if (cb == null || userId == null || appId == null) {
            return;
        }

        if (CB_RESET.equals(cb)) {
            handleReset(userId, appId);
            return;
        }

        if (CB_CALCULATE.equals(cb)) {
            handleCalculate(menuCallback, userId, appId);
        }
    }

    private void handleReset(String userId, String appId) {
        JSONArray cells = new JSONArray();

        cells.add(makeTextFieldCell(CB_EQUIPMENT_COST, ""));
        cells.add(makeTextFieldCell(CB_DOWN_PAYMENT, ""));
        cells.add(makeTextFieldCell(CB_ANNUAL_RATE, ""));
        cells.add(makeTextFieldCell(CB_TERM_MONTHS, ""));
        cells.add(makeTextFieldCell(CB_MONTHLY_PAYMENT, ""));
        cells.add(makeTextFieldCell(CB_RESIDUAL_VALUE, ""));

        cells.add(makeOutputCell(CB_MISSING, "", ""));
        cells.add(makeOutputCell(CB_TOTAL_INTEREST, "Total Interest Over Term", "$") );
        cells.add(makeOutputCell(CB_AVG_INTEREST, "Average Interest per Month", "$") );
        cells.add(makeOutputCell(CB_TOTAL_COST, "Total Cost of Ownership", "$") );

        api.updateMenuCell(userId, MENU_ID, appId, cells, Utils.getUniqueId(), Boolean.FALSE);

        api.sendText(
            userId,
            "All fields and results have been reset.",
            Utils.getUniqueId(),
            null,
            userId,
            new Integer(0),
            Boolean.FALSE,
            null,
            null,
            null,
            null,
            appId
        );
    }

    private void handleCalculate(MenuCallback menuCallback, String userId, String appId) {
        FinanceInputs in = parseInputs(menuCallback);

        if (in.errorMessage != null) {
            showMenuError(userId, appId, in.errorMessage);
            return;
        }

        int emptyCount = 0;
        String missingField = null;
        if (in.equipmentCost == null) { emptyCount++; missingField = CB_EQUIPMENT_COST; }
        if (in.downPayment == null) { emptyCount++; missingField = CB_DOWN_PAYMENT; }
        if (in.annualRatePct == null) { emptyCount++; missingField = CB_ANNUAL_RATE; }
        if (in.termMonths == null) { emptyCount++; missingField = CB_TERM_MONTHS; }
        if (in.monthlyPayment == null) { emptyCount++; missingField = CB_MONTHLY_PAYMENT; }
        if (in.residualValue == null) { emptyCount++; missingField = CB_RESIDUAL_VALUE; }

        if (emptyCount == 0) {
            showMenuError(userId, appId, "All fields are filled. Please leave exactly one field empty to calculate.");
            return;
        }

        if (emptyCount > 1) {
            showMenuError(userId, appId, "More than one field is empty. Please fill exactly five fields and leave one field empty.");
            return;
        }

        FinanceSolution sol;
        try {
            sol = solveForMissing(in, missingField);
        } catch (IllegalArgumentException ex) {
            showMenuError(userId, appId, ex.getMessage());
            return;
        }

        if (sol.errorMessage != null) {
            showMenuError(userId, appId, sol.errorMessage);
            return;
        }

        String missingLabel = labelForCallback(missingField);
        String missingValueText = formatMoneyOrNumber(missingField, sol.missingValue);

        String summary = "Calculated: " + missingLabel + " = " + missingValueText + "\n" +
                         "Total Interest Over Term: $" + formatMoney(sol.totalInterest) + "\n" +
                         "Average Interest per Month: $" + formatMoney(sol.avgInterestPerMonth) + "\n" +
                         "Total Cost of Ownership: $" + formatMoney(sol.totalCost);

        JSONArray cells = new JSONArray();

        cells.add(makeTextFieldCell(missingField, sol.missingFieldValueForTextField));

        cells.add(makeOutputCell(CB_MISSING, "", "Calculated: " + missingLabel + " = " + missingValueText));
        cells.add(makeOutputCell(CB_TOTAL_INTEREST, "Total Interest Over Term", "$" + formatMoney(sol.totalInterest)));
        cells.add(makeOutputCell(CB_AVG_INTEREST, "Average Interest per Month", "$" + formatMoney(sol.avgInterestPerMonth)));
        cells.add(makeOutputCell(CB_TOTAL_COST, "Total Cost of Ownership", "$" + formatMoney(sol.totalCost)));

        api.updateMenuCell(userId, MENU_ID, appId, cells, Utils.getUniqueId(), Boolean.FALSE);

        api.sendText(
            userId,
            summary,
            Utils.getUniqueId(),
            null,
            userId,
            new Integer(0),
            Boolean.FALSE,
            null,
            null,
            null,
            null,
            appId
        );
    }

    private FinanceInputs parseInputs(MenuCallback menuCallback) {
        FinanceInputs in = new FinanceInputs();

        JSONObject values = getValues(menuCallback);

        in.equipmentCost = parseNullableDouble(readValue(values, CB_EQUIPMENT_COST));
        in.downPayment = parseNullableDouble(readValue(values, CB_DOWN_PAYMENT));
        in.annualRatePct = parseNullableDouble(readValue(values, CB_ANNUAL_RATE));
        in.termMonths = parseNullableInteger(readValue(values, CB_TERM_MONTHS));
        in.monthlyPayment = parseNullableDouble(readValue(values, CB_MONTHLY_PAYMENT));
        in.residualValue = parseNullableDouble(readValue(values, CB_RESIDUAL_VALUE));

        if (in.equipmentCost != null && in.equipmentCost.doubleValue() < 0) {
            in.errorMessage = "Equipment Cost must be non-negative.";
            return in;
        }
        if (in.downPayment != null && in.downPayment.doubleValue() < 0) {
            in.errorMessage = "Down Payment must be non-negative.";
            return in;
        }
        if (in.residualValue != null && in.residualValue.doubleValue() < 0) {
            in.errorMessage = "Residual Value must be non-negative.";
            return in;
        }
        if (in.annualRatePct != null && in.annualRatePct.doubleValue() < 0) {
            in.errorMessage = "Annual Interest Rate must be non-negative.";
            return in;
        }
        if (in.termMonths != null && in.termMonths.intValue() <= 0) {
            in.errorMessage = "Term in Months must be greater than 0.";
            return in;
        }
        if (in.monthlyPayment != null && in.monthlyPayment.doubleValue() < 0) {
            in.errorMessage = "Monthly Payment must be non-negative.";
            return in;
        }

        return in;
    }

    private FinanceSolution solveForMissing(FinanceInputs in, String missingField) {
        FinanceSolution sol;

        if (CB_EQUIPMENT_COST.equals(missingField)) {
            sol = solveEquipmentCost(in);
        } else if (CB_DOWN_PAYMENT.equals(missingField)) {
            sol = solveDownPayment(in);
        } else if (CB_RESIDUAL_VALUE.equals(missingField)) {
            sol = solveResidualValue(in);
        } else if (CB_MONTHLY_PAYMENT.equals(missingField)) {
            sol = solveMonthlyPayment(in);
        } else if (CB_TERM_MONTHS.equals(missingField)) {
            sol = solveTermMonths(in);
        } else if (CB_ANNUAL_RATE.equals(missingField)) {
            sol = solveAnnualRate(in);
        } else {
            sol = new FinanceSolution();
            sol.errorMessage = "Unknown missing field.";
        }

        return sol;
    }

    private FinanceSolution solveMonthlyPayment(FinanceInputs in) {
        FinanceSolution sol = new FinanceSolution();

        double P = requiredNonNull(in.equipmentCost, "Equipment Cost");
        double DP = requiredNonNull(in.downPayment, "Down Payment");
        double RV = requiredNonNull(in.residualValue, "Residual Value");
        int n = requiredNonNullInt(in.termMonths, "Term in Months");
        double annual = requiredNonNull(in.annualRatePct, "Annual Interest Rate");

        if (DP > P) {
            sol.errorMessage = "Down Payment cannot exceed Equipment Cost.";
            return sol;
        }
        if (RV > P) {
            sol.errorMessage = "Residual Value cannot exceed Equipment Cost.";
            return sol;
        }

        double principal = P - DP;
        double r = monthlyRateFromAnnualPct(annual);
        if (principal < 0) {
            sol.errorMessage = "Equipment Cost minus Down Payment must be non-negative.";
            return sol;
        }

        double pm = paymentFromPrincipalRateTermAndResidual(principal, r, n, RV);
        if (pm <= 0 || Double.isNaN(pm) || Double.isInfinite(pm)) {
            sol.errorMessage = "Unable to compute Monthly Payment with the provided inputs.";
            return sol;
        }

        return finalizeSolution(sol, CB_MONTHLY_PAYMENT, pm, principal, r, n, RV);
    }

    private FinanceSolution solveResidualValue(FinanceInputs in) {
        FinanceSolution sol = new FinanceSolution();

        double P = requiredNonNull(in.equipmentCost, "Equipment Cost");
        double DP = requiredNonNull(in.downPayment, "Down Payment");
        int n = requiredNonNullInt(in.termMonths, "Term in Months");
        double annual = requiredNonNull(in.annualRatePct, "Annual Interest Rate");
        double pm = requiredNonNull(in.monthlyPayment, "Monthly Payment");

        if (DP > P) {
            sol.errorMessage = "Down Payment cannot exceed Equipment Cost.";
            return sol;
        }

        double principal = P - DP;
        if (principal < 0) {
            sol.errorMessage = "Equipment Cost minus Down Payment must be non-negative.";
            return sol;
        }

        double r = monthlyRateFromAnnualPct(annual);
        double RV = residualFromPayment(principal, r, n, pm);
        if (RV < 0 || Double.isNaN(RV) || Double.isInfinite(RV)) {
            sol.errorMessage = "Unable to compute Residual Value with the provided inputs.";
            return sol;
        }

        return finalizeSolution(sol, CB_RESIDUAL_VALUE, RV, principal, r, n, RV);
    }

    private FinanceSolution solveEquipmentCost(FinanceInputs in) {
        FinanceSolution sol = new FinanceSolution();

        double DP = requiredNonNull(in.downPayment, "Down Payment");
        double RV = requiredNonNull(in.residualValue, "Residual Value");
        int n = requiredNonNullInt(in.termMonths, "Term in Months");
        double annual = requiredNonNull(in.annualRatePct, "Annual Interest Rate");
        double pm = requiredNonNull(in.monthlyPayment, "Monthly Payment");

        double r = monthlyRateFromAnnualPct(annual);
        double principal = principalFromPaymentAndResidual(r, n, pm, RV);
        if (principal < 0 || Double.isNaN(principal) || Double.isInfinite(principal)) {
            sol.errorMessage = "Unable to compute Equipment Cost with the provided inputs.";
            return sol;
        }

        double P = principal + DP;
        if (P < 0) {
            sol.errorMessage = "Computed Equipment Cost is invalid.";
            return sol;
        }

        return finalizeSolution(sol, CB_EQUIPMENT_COST, P, principal, r, n, RV);
    }

    private FinanceSolution solveDownPayment(FinanceInputs in) {
        FinanceSolution sol = new FinanceSolution();

        double P = requiredNonNull(in.equipmentCost, "Equipment Cost");
        double RV = requiredNonNull(in.residualValue, "Residual Value");
        int n = requiredNonNullInt(in.termMonths, "Term in Months");
        double annual = requiredNonNull(in.annualRatePct, "Annual Interest Rate");
        double pm = requiredNonNull(in.monthlyPayment, "Monthly Payment");

        if (RV > P) {
            sol.errorMessage = "Residual Value cannot exceed Equipment Cost.";
            return sol;
        }

        double r = monthlyRateFromAnnualPct(annual);
        double principal = principalFromPaymentAndResidual(r, n, pm, RV);
        if (principal < 0 || Double.isNaN(principal) || Double.isInfinite(principal)) {
            sol.errorMessage = "Unable to compute Down Payment with the provided inputs.";
            return sol;
        }

        double DP = P - principal;
        if (DP < 0) {
            sol.errorMessage = "Computed Down Payment is negative. Check your inputs.";
            return sol;
        }

        return finalizeSolution(sol, CB_DOWN_PAYMENT, DP, principal, r, n, RV);
    }

    private FinanceSolution solveTermMonths(FinanceInputs in) {
        FinanceSolution sol = new FinanceSolution();

        double P = requiredNonNull(in.equipmentCost, "Equipment Cost");
        double DP = requiredNonNull(in.downPayment, "Down Payment");
        double RV = requiredNonNull(in.residualValue, "Residual Value");
        double annual = requiredNonNull(in.annualRatePct, "Annual Interest Rate");
        double pm = requiredNonNull(in.monthlyPayment, "Monthly Payment");

        if (DP > P) {
            sol.errorMessage = "Down Payment cannot exceed Equipment Cost.";
            return sol;
        }
        if (RV > P) {
            sol.errorMessage = "Residual Value cannot exceed Equipment Cost.";
            return sol;
        }

        double principal = P - DP;
        if (principal < 0) {
            sol.errorMessage = "Equipment Cost minus Down Payment must be non-negative.";
            return sol;
        }

        double r = monthlyRateFromAnnualPct(annual);
        int n = termFromPayment(principal, r, pm, RV);
        if (n <= 0) {
            sol.errorMessage = "Unable to compute Term in Months with the provided inputs.";
            return sol;
        }

        return finalizeSolution(sol, CB_TERM_MONTHS, (double) n, principal, r, n, RV);
    }

    private FinanceSolution solveAnnualRate(FinanceInputs in) {
        FinanceSolution sol = new FinanceSolution();

        double P = requiredNonNull(in.equipmentCost, "Equipment Cost");
        double DP = requiredNonNull(in.downPayment, "Down Payment");
        double RV = requiredNonNull(in.residualValue, "Residual Value");
        int n = requiredNonNullInt(in.termMonths, "Term in Months");
        double pm = requiredNonNull(in.monthlyPayment, "Monthly Payment");

        if (DP > P) {
            sol.errorMessage = "Down Payment cannot exceed Equipment Cost.";
            return sol;
        }
        if (RV > P) {
            sol.errorMessage = "Residual Value cannot exceed Equipment Cost.";
            return sol;
        }

        double principal = P - DP;
        if (principal < 0) {
            sol.errorMessage = "Equipment Cost minus Down Payment must be non-negative.";
            return sol;
        }

        Double r = solveMonthlyRateBisection(principal, n, RV, pm);
        if (r == null) {
            sol.errorMessage = "Unable to compute Annual Interest Rate with the provided inputs.";
            return sol;
        }

        double annualPct = r.doubleValue() * 12.0 * 100.0;
        if (annualPct < 0 || Double.isNaN(annualPct) || Double.isInfinite(annualPct)) {
            sol.errorMessage = "Computed Annual Interest Rate is invalid.";
            return sol;
        }

        sol = finalizeSolution(sol, CB_ANNUAL_RATE, annualPct, principal, r.doubleValue(), n, RV);
        return sol;
    }

    private FinanceSolution finalizeSolution(FinanceSolution sol, String missingField, double missingValue, double principal, double r, int n, double RV) {
        sol.missingField = missingField;
        sol.missingValue = missingValue;

        double pm;
        if (CB_MONTHLY_PAYMENT.equals(missingField)) {
            pm = missingValue;
        } else {
            pm = paymentFromPrincipalRateTermAndResidual(principal, r, n, RV);
        }

        double totalPaid = pm * (double) n;
        double totalInterest = totalPaid + RV - principal;
        if (totalInterest < 0 && totalInterest > -0.01) {
            totalInterest = 0.0;
        }

        sol.totalInterest = totalInterest;
        sol.avgInterestPerMonth = totalInterest / (double) n;
        sol.totalCost = totalPaid + requiredNonNeg(RV) + 0.0;

        if (CB_TERM_MONTHS.equals(missingField)) {
            sol.missingFieldValueForTextField = String.valueOf((int) Math.round(missingValue));
        } else if (CB_ANNUAL_RATE.equals(missingField)) {
            sol.missingFieldValueForTextField = formatRate(missingValue);
        } else {
            sol.missingFieldValueForTextField = formatMoney(missingValue);
        }

        if (sol.totalCost < 0 || Double.isNaN(sol.totalCost) || Double.isInfinite(sol.totalCost)) {
            sol.errorMessage = "Computed totals are invalid. Please check inputs.";
        }

        return sol;
    }

    private void showMenuError(String userId, String appId, String message) {
        JSONArray cells = new JSONArray();
        cells.add(makeOutputCell(CB_MISSING, "", message));
        cells.add(makeOutputCell(CB_TOTAL_INTEREST, "Total Interest Over Term", "$") );
        cells.add(makeOutputCell(CB_AVG_INTEREST, "Average Interest per Month", "$") );
        cells.add(makeOutputCell(CB_TOTAL_COST, "Total Cost of Ownership", "$") );

        api.updateMenuCell(userId, MENU_ID, appId, cells, Utils.getUniqueId(), Boolean.FALSE);

        api.sendText(
            userId,
            message,
            Utils.getUniqueId(),
            null,
            userId,
            new Integer(0),
            Boolean.FALSE,
            null,
            null,
            null,
            null,
            appId
        );
    }

    private static String getCallback(MenuCallback menuCallback) {
        try {
            return (String) menuCallback.getClass().getMethod("getCallback", new Class[0]).invoke(menuCallback, new Object[0]);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String getUserId(MenuCallback menuCallback) {
        try {
            return (String) menuCallback.getClass().getMethod("getUserId", new Class[0]).invoke(menuCallback, new Object[0]);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String getAppId(MenuCallback menuCallback) {
        try {
            return (String) menuCallback.getClass().getMethod("getAppId", new Class[0]).invoke(menuCallback, new Object[0]);
        } catch (Throwable t) {
            return null;
        }
    }

    private static JSONObject getValues(MenuCallback menuCallback) {
        try {
            return (JSONObject) menuCallback.getClass().getMethod("getValues", new Class[0]).invoke(menuCallback, new Object[0]);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String readValue(JSONObject values, String key) {
        if (values == null || key == null) {
            return null;
        }
        Object v = values.get(key);
        if (v == null) {
            return null;
        }
        return String.valueOf(v).trim();
    }

    private static Double parseNullableDouble(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() == 0) {
            return null;
        }
        try {
            return new Double(Double.parseDouble(t));
        } catch (Exception e) {
            return null;
        }
    }

    private static Integer parseNullableInteger(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() == 0) {
            return null;
        }
        try {
            double d = Double.parseDouble(t);
            int i = (int) Math.round(d);
            return new Integer(i);
        } catch (Exception e) {
            return null;
        }
    }

    private static double monthlyRateFromAnnualPct(double annualPct) {
        return (annualPct / 100.0) / 12.0;
    }

    private static double paymentFromPrincipalRateTermAndResidual(double principal, double r, int n, double residual) {
        if (n <= 0) {
            return Double.NaN;
        }
        if (Math.abs(r) < 1e-12) {
            return (principal - residual) / (double) n;
        }
        double pow = Math.pow(1.0 + r, n);
        double denom = 1.0 - (1.0 / pow);
        if (denom == 0.0) {
            return Double.NaN;
        }
        double annuity = principal * r / denom;
        double residualComponent = residual * r / (pow - 1.0);
        return annuity - residualComponent;
    }

    private static double principalFromPaymentAndResidual(double r, int n, double pm, double residual) {
        if (n <= 0) {
            return Double.NaN;
        }
        if (Math.abs(r) < 1e-12) {
            return (pm * (double) n) + residual;
        }
        double pow = Math.pow(1.0 + r, n);
        double denom = 1.0 - (1.0 / pow);
        if (denom == 0.0) {
            return Double.NaN;
        }
        double pvAnnuity = pm * denom / r;
        double pvResidual = residual / pow;
        return pvAnnuity + pvResidual;
    }

    private static double residualFromPayment(double principal, double r, int n, double pm) {
        if (n <= 0) {
            return Double.NaN;
        }
        if (Math.abs(r) < 1e-12) {
            return principal - (pm * (double) n);
        }
        double pow = Math.pow(1.0 + r, n);
        double denom = 1.0 - (1.0 / pow);
        if (denom == 0.0) {
            return Double.NaN;
        }
        double pvAnnuity = pm * denom / r;
        double pvResidual = principal - pvAnnuity;
        return pvResidual * pow;
    }

    private static int termFromPayment(double principal, double r, double pm, double residual) {
        if (pm <= 0) {
            return -1;
        }
        if (Math.abs(r) < 1e-12) {
            double n = (principal - residual) / pm;
            if (n <= 0) {
                return -1;
            }
            return (int) Math.round(n);
        }
        double A = pm - (principal * r);
        double B = pm - (residual * r);
        if (A <= 0 || B <= 0) {
            return -1;
        }
        double ratio = B / A;
        if (ratio <= 0) {
            return -1;
        }
        double nVal = Math.log(ratio) / Math.log(1.0 + r);
        if (Double.isNaN(nVal) || Double.isInfinite(nVal) || nVal <= 0) {
            return -1;
        }
        int n = (int) Math.round(nVal);
        if (n < 1) {
            n = 1;
        }
        return n;
    }

    private static Double solveMonthlyRateBisection(double principal, int n, double residual, double pmTarget) {
        if (n <= 0 || pmTarget <= 0 || principal < 0 || residual < 0) {
            return null;
        }

        double low = 0.0;
        double high = 1.0;

        double pmLow = paymentFromPrincipalRateTermAndResidual(principal, low, n, residual);
        double pmHigh = paymentFromPrincipalRateTermAndResidual(principal, high, n, residual);

        int expand = 0;
        while ((Double.isNaN(pmHigh) || pmHigh < pmTarget) && expand < 30) {
            high = high * 2.0;
            pmHigh = paymentFromPrincipalRateTermAndResidual(principal, high, n, residual);
            expand++;
            if (high > 1000.0) {
                break;
            }
        }

        if (Double.isNaN(pmLow) || Double.isNaN(pmHigh)) {
            return null;
        }
        if (pmTarget < pmLow) {
            return null;
        }
        if (pmTarget > pmHigh) {
            return null;
        }

        double mid = 0.0;
        int iter = 0;
        while (iter < 80) {
            mid = (low + high) / 2.0;
            double pmMid = paymentFromPrincipalRateTermAndResidual(principal, mid, n, residual);
            if (Double.isNaN(pmMid) || Double.isInfinite(pmMid)) {
                return null;
            }
            double diff = pmMid - pmTarget;
            if (Math.abs(diff) < 1e-10) {
                return new Double(mid);
            }
            if (diff > 0) {
                high = mid;
            } else {
                low = mid;
            }
            iter++;
        }

        return new Double(mid);
    }

    private static String labelForCallback(String cb) {
        if (CB_EQUIPMENT_COST.equals(cb)) {
            return "Equipment Cost";
        }
        if (CB_DOWN_PAYMENT.equals(cb)) {
            return "Down Payment";
        }
        if (CB_ANNUAL_RATE.equals(cb)) {
            return "Annual Interest Rate";
        }
        if (CB_TERM_MONTHS.equals(cb)) {
            return "Term in Months";
        }
        if (CB_MONTHLY_PAYMENT.equals(cb)) {
            return "Monthly Payment";
        }
        if (CB_RESIDUAL_VALUE.equals(cb)) {
            return "Residual Value";
        }
        return cb;
    }

    private static String formatMoneyOrNumber(String cb, double v) {
        if (CB_ANNUAL_RATE.equals(cb)) {
            return formatRate(v) + "%";
        }
        if (CB_TERM_MONTHS.equals(cb)) {
            return String.valueOf((int) Math.round(v));
        }
        return "$" + formatMoney(v);
    }

    private static String formatMoney(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return "0.00";
        }
        double rounded = Math.round(v * 100.0) / 100.0;
        String s = String.format(Locale.US, "%.2f", new Double(rounded));
        if (s.startsWith("-0.00")) {
            s = "0.00";
        }
        return s;
    }

    private static String formatRate(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return "0.00";
        }
        double rounded = Math.round(v * 100.0) / 100.0;
        String s = String.format(Locale.US, "%.2f", new Double(rounded));
        if (s.startsWith("-0.00")) {
            s = "0.00";
        }
        return s;
    }

    private static double requiredNonNull(Double d, String name) {
        if (d == null) {
            throw new IllegalArgumentException(name + " is required.");
        }
        return d.doubleValue();
    }

    private static int requiredNonNullInt(Integer i, String name) {
        if (i == null) {
            throw new IllegalArgumentException(name + " is required.");
        }
        return i.intValue();
    }

    private static double requiredNonNeg(double v) {
        return v < 0 ? 0.0 : v;
    }

    private static JSONObject makeTextFieldCell(String callback, String value) {
        JSONObject cell = new JSONObject();
        cell.put("callback", callback);
        JSONArray vArr = new JSONArray();
        JSONObject vObj = new JSONObject();
        vObj.put("id", callback);
        vObj.put("value", value == null ? "" : value);
        vArr.add(vObj);
        cell.put("value", vArr);
        return cell;
    }

    private static JSONObject makeOutputCell(String callback, String headline, String subhead) {
        JSONObject cell = new JSONObject();
        cell.put("callback", callback);
        if (headline != null) {
            cell.put("headline", headline);
        }
        if (subhead != null) {
            cell.put("subhead", subhead);
        }
        return cell;
    }

    private static class FinanceInputs {
        Double equipmentCost;
        Double downPayment;
        Double annualRatePct;
        Integer termMonths;
        Double monthlyPayment;
        Double residualValue;
        String errorMessage;
    }

    private static class FinanceSolution {
        String missingField;
        double missingValue;
        String missingFieldValueForTextField;
        double totalInterest;
        double avgInterestPerMonth;
        double totalCost;
        String errorMessage;
    }
}
