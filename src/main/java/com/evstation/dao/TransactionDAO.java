package com.evstation.dao;

import com.evstation.database.DatabaseManager;
import com.evstation.model.Bill;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class TransactionDAO {
    public record TransactionSummary(String invoice, String sessionId, double energyKwh, double amount) { }

    public List<TransactionSummary> findAllSummaries() {
        List<TransactionSummary> result = new ArrayList<>();
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT invoice_number,session_id,energy_kwh,amount FROM transactions ORDER BY amount DESC");
             ResultSet rows = ps.executeQuery()) {
            while (rows.next()) result.add(new TransactionSummary(rows.getString("invoice_number"),
                    rows.getString("session_id"), rows.getDouble("energy_kwh"), rows.getDouble("amount")));
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) System.err.println("Transaction load failed: " + e.getMessage());
        }
        return result;
    }

    public boolean insert(Bill bill) {
        String sql = "INSERT INTO transactions " +
                "(invoice_number,session_id,energy_kwh,base_rate,subtotal,discount_amount,tax_amount,amount,payment_mode,billed_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            c.setAutoCommit(false);
            try {
                if (bill.getPaymentMode() == com.evstation.enums.PaymentMode.WALLET) {
                    try (PreparedStatement debit = c.prepareStatement(
                            "UPDATE drivers SET wallet_balance=wallet_balance-? " +
                                    "WHERE driver_id=? AND wallet_balance>=?")) {
                        debit.setDouble(1, bill.getTotalPayable());
                        debit.setString(2, bill.getSession().getDriver().getDriverId());
                        debit.setDouble(3, bill.getTotalPayable());
                        if (debit.executeUpdate() != 1) throw new SQLException("Insufficient wallet balance or driver not found");
                    }
                }
                ps.setString(1, bill.getInvoiceNumber());
                ps.setString(2, bill.getSession().getSessionId());
                ps.setDouble(3, bill.getEnergyKwh());
                ps.setDouble(4, bill.getBaseRate());
                ps.setDouble(5, bill.getSubtotal());
                ps.setDouble(6, bill.getDiscountAmount());
                ps.setDouble(7, bill.getTaxAmount());
                ps.setDouble(8, bill.getTotalPayable());
                ps.setString(9, bill.getPaymentMode().name());
                ps.setTimestamp(10, Timestamp.valueOf(bill.getBilledAt()));
                ps.executeUpdate();
                c.commit();
                return true;
            } catch (SQLException e) {
                try {
                    c.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        } catch (SQLException e) {
            if (DatabaseManager.hasSuccessfulConnection()) {
                System.err.println("Transaction DAO: " + e.getMessage());
            }
            return false;
        }
    }
}
