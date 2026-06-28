import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpExchange;
import java.net.InetSocketAddress;
import java.io.*;
import java.sql.*;

public class PharmacyServer {
    private static Connection dbConnection;
    private static final String DB_URL = "jdbc:mysql://localhost:3306/pharmacy_db";
    private static final String DB_USER = "root";
    private static final String DB_PASSWORD = "Niki2007*";
    
    public static void main(String[] args) throws Exception {
        System.out.println("Starting Pharmacy Server...");
        connectToDatabase();
        
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        
        // Static file handler
        server.createContext("/", new StaticFileHandler());
        
        // Authentication
        server.createContext("/api/auth/login", new LoginHandler());
        
        // Inventory
        server.createContext("/api/inventory", new InventoryHandler());
        server.createContext("/api/inventory/add", new AddMedicineHandler());
        server.createContext("/api/inventory/dispose", new DisposeMedicineHandler());
        server.createContext("/api/inventory/update", new UpdateInventoryHandler());  // NEW!
        
        // Customer management
        server.createContext("/api/customers", new CustomersHandler());
        server.createContext("/api/customers/add", new AddCustomerHandler());
        
        // Sales
        server.createContext("/api/sales/add", new AddSaleHandler());
        server.createContext("/api/sales/today", new TodaySalesHandler());
        
        // Sales Report APIs
        server.createContext("/api/sales/all", new AllSalesHandler());
        server.createContext("/api/sales/stats", new SalesStatsHandler());
        server.createContext("/api/sales/range", new SalesRangeHandler());
        
        // Admin API - Add Pharmacist
        server.createContext("/api/admin/add-pharmacist", new AddPharmacistHandler());
        
        // Disposed Records API
        server.createContext("/api/disposed-records", new DisposedRecordsHandler());
        
        server.setExecutor(null);
        server.start();
        
        System.out.println("==========================================");
        System.out.println("SUCCESS: Pharmacy Server Started!");
        System.out.println("URL: http://localhost:8080");
        System.out.println("Login: NIKSHITHA V / pharm123");
        System.out.println("FEATURES ENABLED:");
        System.out.println("  - Add Medicine");
        System.out.println("  - Customer Management");
        System.out.println("  - Sales Processing");
        System.out.println("  - Today's Sales Tracking");
        System.out.println("  - Sales Reports (All Sales, Stats, Range)");
        System.out.println("  - Dispose Expired Medicines (Manual with Record)");
        System.out.println("  - Admin: Add Pharmacist");
        System.out.println("  - Disposed Records Report");
        System.out.println("  - Update Inventory (Edit Medicine)");
        System.out.println("==========================================");
    }
    
    private static void connectToDatabase() {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            dbConnection = DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD);
            System.out.println("SUCCESS: Connected to MySQL");
        } catch (ClassNotFoundException e) {
            System.err.println("ERROR: MySQL JDBC Driver not found!");
            System.err.println("Make sure mysql-connector-j-8.0.33.jar is in lib folder");
        } catch (SQLException e) {
            System.err.println("ERROR: Database connection failed: " + e.getMessage());
            System.err.println("Check your MySQL password in the code");
        }
    }
    
    // ============================================
    // Static File Handler
    // ============================================
    static class StaticFileHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/")) path = "/index.html";
            
            String filePath = "frontend" + path;
            File file = new File(filePath);
            
            if (file.exists() && !file.isDirectory()) {
                String contentType = "text/html";
                if (path.endsWith(".css")) contentType = "text/css";
                if (path.endsWith(".js")) contentType = "application/javascript";
                
                exchange.getResponseHeaders().set("Content-Type", contentType);
                exchange.sendResponseHeaders(200, file.length());
                
                OutputStream os = exchange.getResponseBody();
                FileInputStream fis = new FileInputStream(file);
                byte[] buffer = new byte[4096];
                int bytesRead;
                while ((bytesRead = fis.read(buffer)) != -1) {
                    os.write(buffer, 0, bytesRead);
                }
                fis.close();
                os.close();
            } else {
                String response = "404 - File not found: " + path;
                exchange.sendResponseHeaders(404, response.length());
                exchange.getResponseBody().write(response.getBytes());
                exchange.close();
            }
        }
    }
    
        // ============================================
    // Login Handler - CHECKS DATABASE for all users
    // ============================================
    static class LoginHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String query = exchange.getRequestURI().getQuery();
            String response = "{\"success\":false}";
            
            if (query != null) {
                String[] params = query.split("&");
                String username = "";
                String password = "";
                
                for (String param : params) {
                    String[] keyValue = param.split("=");
                    if (keyValue.length == 2) {
                        if (keyValue[0].equals("username")) username = keyValue[1];
                        if (keyValue[0].equals("password")) password = keyValue[1];
                    }
                }
                
                if (!username.isEmpty() && !password.isEmpty()) {
                    try {
                        String sql = "SELECT username, password, role, full_name FROM users WHERE username = ? AND password = ?";
                        PreparedStatement pstmt = dbConnection.prepareStatement(sql);
                        pstmt.setString(1, username);
                        pstmt.setString(2, password);
                        ResultSet rs = pstmt.executeQuery();
                        
                        if (rs.next()) {
                            String role = rs.getString("role");
                            String name = rs.getString("full_name");
                            response = "{\"success\":true,\"name\":\"" + name + "\",\"role\":\"" + role + "\"}";
                            System.out.println("LOGIN SUCCESS: " + username);
                        } else {
                            System.out.println("LOGIN FAILED: " + username);
                            response = "{\"success\":false,\"error\":\"Invalid username or password\"}";
                        }
                        rs.close();
                        pstmt.close();
                        
                    } catch (SQLException e) {
                        response = "{\"success\":false,\"error\":\"" + e.getMessage() + "\"}";
                        e.printStackTrace();
                    }
                }
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // Inventory Handler
    // ============================================
    static class InventoryHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "[";
            
            try {
                if (dbConnection != null && !dbConnection.isClosed()) {
                    String sql = "SELECT b.batch_id, m.medicine_name, m.category, b.batch_number, b.quantity, b.selling_price, b.expiry_date " +
                                 "FROM medicine_batch b " +
                                 "JOIN medicine_master m ON b.medicine_id = m.medicine_id " +
                                 "ORDER BY b.expiry_date";
                    
                    Statement stmt = dbConnection.createStatement();
                    ResultSet rs = stmt.executeQuery(sql);
                    
                    boolean first = true;
                    while (rs.next()) {
                        if (!first) response += ",";
                        first = false;
                        
                        String category = rs.getString("category");
                        if (category == null || category.trim().isEmpty()) {
                            category = "Other";
                        }
                        
                        response += "{";
                        response += "\"batchId\":" + rs.getInt("batch_id") + ",";
                        response += "\"name\":\"" + escapeJson(rs.getString("medicine_name")) + "\",";
                        response += "\"category\":\"" + escapeJson(category) + "\",";
                        response += "\"batch\":\"" + escapeJson(rs.getString("batch_number")) + "\",";
                        response += "\"qty\":" + rs.getInt("quantity") + ",";
                        response += "\"price\":" + rs.getDouble("selling_price") + ",";
                        response += "\"expiry\":\"" + rs.getDate("expiry_date") + "\"";
                        response += "}";
                    }
                    rs.close();
                    stmt.close();
                } else {
                    response += "{\"name\":\"Paracetamol\",\"category\":\"Painkiller\",\"batch\":\"PAR-001\",\"qty\":100,\"price\":15.00,\"expiry\":\"2025-12-31\"},";
                    response += "{\"name\":\"Amoxicillin\",\"category\":\"Antibiotic\",\"batch\":\"AMX-001\",\"qty\":80,\"price\":45.00,\"expiry\":\"2025-08-31\"}";
                }
            } catch (SQLException e) {
                response += "{\"name\":\"Paracetamol\",\"category\":\"Painkiller\",\"batch\":\"PAR-001\",\"qty\":100,\"price\":15.00,\"expiry\":\"2025-12-31\"}";
                e.printStackTrace();
            }
            
            response += "]";
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // UPDATE INVENTORY Handler - NEW! (For editing medicine)
    // ============================================
    static class UpdateInventoryHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "{\"success\":false}";
            
            if ("PUT".equals(exchange.getRequestMethod())) {
                String query = exchange.getRequestURI().getQuery();
                if (query != null && query.contains("batchId")) {
                    String batchId = query.split("=")[1];
                    
                    try {
                        InputStreamReader isr = new InputStreamReader(exchange.getRequestBody());
                        BufferedReader br = new BufferedReader(isr);
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = br.readLine()) != null) {
                            sb.append(line);
                        }
                        String body = sb.toString();
                        
                        double sellingPrice = Double.parseDouble(extractValue(body, "sellingPrice"));
                        int quantity = Integer.parseInt(extractValue(body, "quantity"));
                        
                        String sql = "UPDATE medicine_batch SET selling_price = ?, quantity = ? WHERE batch_id = ?";
                        PreparedStatement pstmt = dbConnection.prepareStatement(sql);
                        pstmt.setDouble(1, sellingPrice);
                        pstmt.setInt(2, quantity);
                        pstmt.setInt(3, Integer.parseInt(batchId));
                        
                        int result = pstmt.executeUpdate();
                        if (result > 0) {
                            response = "{\"success\":true}";
                            System.out.println("SUCCESS: Updated batch " + batchId + " - New Price: ₹" + sellingPrice + ", New Qty: " + quantity);
                        } else {
                            response = "{\"success\":false,\"error\":\"Batch not found\"}";
                        }
                    } catch (Exception e) {
                        response = "{\"success\":false,\"error\":\"" + e.getMessage() + "\"}";
                        e.printStackTrace();
                    }
                }
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // Add Medicine Handler
    // ============================================
    static class AddMedicineHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "{\"success\":false}";
            
            if ("POST".equals(exchange.getRequestMethod())) {
                try {
                    InputStreamReader isr = new InputStreamReader(exchange.getRequestBody());
                    BufferedReader br = new BufferedReader(isr);
                    StringBuilder requestBody = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) {
                        requestBody.append(line);
                    }
                    
                    String body = requestBody.toString();
                    
                    String name = extractValue(body, "name");
                    String batch = extractValue(body, "batch");
                    String supplier = extractValue(body, "supplier");
                    String category = extractValue(body, "category");
                    double purchasePrice = Double.parseDouble(extractValue(body, "purchasePrice"));
                    double sellingPrice = Double.parseDouble(extractValue(body, "sellingPrice"));
                    int quantity = Integer.parseInt(extractValue(body, "quantity"));
                    String expiryDate = extractValue(body, "expiryDate");
                    boolean prescriptionRequired = Boolean.parseBoolean(extractValue(body, "prescriptionRequired"));
                    
                    System.out.println("Adding medicine: " + name + " - Batch: " + batch);
                    
                    if (dbConnection != null && !dbConnection.isClosed()) {
                        dbConnection.setAutoCommit(false);
                        
                        try {
                            String checkSql = "SELECT medicine_id FROM medicine_master WHERE medicine_name = ?";
                            PreparedStatement checkStmt = dbConnection.prepareStatement(checkSql);
                            checkStmt.setString(1, name);
                            ResultSet rs = checkStmt.executeQuery();
                            
                            int medicineId;
                            if (rs.next()) {
                                medicineId = rs.getInt("medicine_id");
                                String updateCategorySql = "UPDATE medicine_master SET category = ? WHERE medicine_id = ?";
                                PreparedStatement updateStmt = dbConnection.prepareStatement(updateCategorySql);
                                updateStmt.setString(1, category);
                                updateStmt.setInt(2, medicineId);
                                updateStmt.executeUpdate();
                            } else {
                                String insertMedicineSql = "INSERT INTO medicine_master (medicine_name, category) VALUES (?, ?)";
                                PreparedStatement insertMedicineStmt = dbConnection.prepareStatement(insertMedicineSql, Statement.RETURN_GENERATED_KEYS);
                                insertMedicineStmt.setString(1, name);
                                insertMedicineStmt.setString(2, category);
                                insertMedicineStmt.executeUpdate();
                                
                                ResultSet generatedKeys = insertMedicineStmt.getGeneratedKeys();
                                if (generatedKeys.next()) {
                                    medicineId = generatedKeys.getInt(1);
                                } else {
                                    throw new SQLException("Failed to get medicine ID");
                                }
                            }
                            
                            String insertBatchSql = "INSERT INTO medicine_batch (medicine_id, supplier_id, batch_number, purchase_price, selling_price, quantity, expiry_date) VALUES (?, ?, ?, ?, ?, ?, ?)";
                            PreparedStatement insertBatchStmt = dbConnection.prepareStatement(insertBatchSql);
                            insertBatchStmt.setInt(1, medicineId);
                            insertBatchStmt.setInt(2, Integer.parseInt(supplier));
                            insertBatchStmt.setString(3, batch);
                            insertBatchStmt.setDouble(4, purchasePrice);
                            insertBatchStmt.setDouble(5, sellingPrice);
                            insertBatchStmt.setInt(6, quantity);
                            insertBatchStmt.setDate(7, java.sql.Date.valueOf(expiryDate));
                            
                            int result = insertBatchStmt.executeUpdate();
                            
                            if (prescriptionRequired) {
                                String checkInfoSql = "SELECT info_id FROM medicine_info WHERE medicine_id = ?";
                                PreparedStatement checkInfoStmt = dbConnection.prepareStatement(checkInfoSql);
                                checkInfoStmt.setInt(1, medicineId);
                                ResultSet infoRs = checkInfoStmt.executeQuery();
                                
                                if (infoRs.next()) {
                                    String updateInfoSql = "UPDATE medicine_info SET prescription_required = ? WHERE medicine_id = ?";
                                    PreparedStatement updateInfoStmt = dbConnection.prepareStatement(updateInfoSql);
                                    updateInfoStmt.setBoolean(1, true);
                                    updateInfoStmt.setInt(2, medicineId);
                                    updateInfoStmt.executeUpdate();
                                } else {
                                    String insertInfoSql = "INSERT INTO medicine_info (medicine_id, prescription_required) VALUES (?, ?)";
                                    PreparedStatement insertInfoStmt = dbConnection.prepareStatement(insertInfoSql);
                                    insertInfoStmt.setInt(1, medicineId);
                                    insertInfoStmt.setBoolean(2, true);
                                    insertInfoStmt.executeUpdate();
                                }
                            }
                            
                            dbConnection.commit();
                            
                            if (result > 0) {
                                response = "{\"success\":true}";
                                System.out.println("SUCCESS: Medicine added successfully: " + name);
                            }
                            
                        } catch (SQLException e) {
                            dbConnection.rollback();
                            throw e;
                        } finally {
                            dbConnection.setAutoCommit(true);
                        }
                    }
                    
                } catch (Exception e) {
                    response = "{\"success\":false,\"error\":\"" + e.getMessage() + "\"}";
                    System.err.println("ERROR: Error adding medicine: " + e.getMessage());
                    e.printStackTrace();
                }
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // DISPOSE MEDICINE Handler
    // ============================================
    static class DisposeMedicineHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "{\"success\":false}";
            
            if ("DELETE".equals(exchange.getRequestMethod())) {
                String query = exchange.getRequestURI().getQuery();
                if (query != null && query.contains("batchId")) {
                    String batchId = query.split("=")[1];
                    
                    String body = "";
                    try {
                        InputStreamReader isr = new InputStreamReader(exchange.getRequestBody());
                        BufferedReader br = new BufferedReader(isr);
                        StringBuilder requestBody = new StringBuilder();
                        String line;
                        while ((line = br.readLine()) != null) {
                            requestBody.append(line);
                        }
                        body = requestBody.toString();
                    } catch (Exception e) {
                        // No body
                    }
                    
                    String reason = extractValue(body, "reason");
                    if (reason.isEmpty()) reason = "Expired";
                    String notes = extractValue(body, "notes");
                    String disposedBy = extractValue(body, "disposedBy");
                    if (disposedBy.isEmpty()) disposedBy = "Pharmacist";
                    
                    try {
                        String selectSql = "SELECT m.medicine_name, b.batch_number, b.purchase_price, b.quantity " +
                                           "FROM medicine_batch b " +
                                           "JOIN medicine_master m ON b.medicine_id = m.medicine_id " +
                                           "WHERE b.batch_id = ?";
                        PreparedStatement selectStmt = dbConnection.prepareStatement(selectSql);
                        selectStmt.setInt(1, Integer.parseInt(batchId));
                        ResultSet rs = selectStmt.executeQuery();
                        
                        String medicineName = "";
                        String batchNumber = "";
                        double lossAmount = 0;
                        int disposedQty = 0;
                        
                        if (rs.next()) {
                            medicineName = rs.getString("medicine_name");
                            batchNumber = rs.getString("batch_number");
                            disposedQty = rs.getInt("quantity");
                            lossAmount = disposedQty * rs.getDouble("purchase_price");
                        }
                        rs.close();
                        selectStmt.close();
                        
                        String createTableSql = "CREATE TABLE IF NOT EXISTS disposal_records (" +
                                                "disposal_id INT AUTO_INCREMENT PRIMARY KEY," +
                                                "batch_id INT," +
                                                "medicine_name VARCHAR(200)," +
                                                "batch_number VARCHAR(100)," +
                                                "quantity INT," +
                                                "loss_amount DECIMAL(10,2)," +
                                                "reason VARCHAR(100)," +
                                                "notes TEXT," +
                                                "disposed_by VARCHAR(100)," +
                                                "disposed_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
                                                ")";
                        Statement createStmt = dbConnection.createStatement();
                        createStmt.execute(createTableSql);
                        
                        String insertSql = "INSERT INTO disposal_records (batch_id, medicine_name, batch_number, quantity, loss_amount, reason, notes, disposed_by) " +
                                           "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
                        PreparedStatement insertStmt = dbConnection.prepareStatement(insertSql);
                        insertStmt.setInt(1, Integer.parseInt(batchId));
                        insertStmt.setString(2, medicineName);
                        insertStmt.setString(3, batchNumber);
                        insertStmt.setInt(4, disposedQty);
                        insertStmt.setDouble(5, lossAmount);
                        insertStmt.setString(6, reason);
                        insertStmt.setString(7, notes);
                        insertStmt.setString(8, disposedBy);
                        insertStmt.executeUpdate();
                        
                        String deleteSql = "DELETE FROM medicine_batch WHERE batch_id = ? AND expiry_date < CURDATE()";
                        PreparedStatement deleteStmt = dbConnection.prepareStatement(deleteSql);
                        deleteStmt.setInt(1, Integer.parseInt(batchId));
                        int result = deleteStmt.executeUpdate();
                        
                        if (result > 0) {
                            response = "{\"success\":true}";
                            System.out.println("========================================");
                            System.out.println("DISPOSAL RECORD CREATED:");
                            System.out.println("  Medicine: " + medicineName);
                            System.out.println("  Batch: " + batchNumber);
                            System.out.println("  Quantity: " + disposedQty);
                            System.out.println("  Loss Amount: ₹" + lossAmount);
                            System.out.println("  Reason: " + reason);
                            System.out.println("  Disposed By: " + disposedBy);
                            System.out.println("  Notes: " + (notes.isEmpty() ? "None" : notes));
                            System.out.println("========================================");
                        } else {
                            response = "{\"success\":false,\"error\":\"Batch not found or not expired\"}";
                        }
                        
                    } catch (SQLException e) {
                        response = "{\"success\":false,\"error\":\"" + e.getMessage() + "\"}";
                        e.printStackTrace();
                    }
                }
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // DISPOSED RECORDS Handler
    // ============================================
    static class DisposedRecordsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "[]";
            try {
                String sql = "SELECT medicine_name, batch_number, quantity, loss_amount, reason, notes, disposed_by, disposed_date FROM disposal_records ORDER BY disposed_date DESC";
                Statement stmt = dbConnection.createStatement();
                ResultSet rs = stmt.executeQuery(sql);
                StringBuilder json = new StringBuilder("[");
                boolean first = true;
                while (rs.next()) {
                    if (!first) json.append(",");
                    first = false;
                    json.append("{");
                    json.append("\"medicine_name\":\"").append(escapeJson(rs.getString("medicine_name"))).append("\",");
                    json.append("\"batch_number\":\"").append(escapeJson(rs.getString("batch_number"))).append("\",");
                    json.append("\"quantity\":").append(rs.getInt("quantity")).append(",");
                    json.append("\"loss_amount\":").append(rs.getDouble("loss_amount")).append(",");
                    json.append("\"reason\":\"").append(escapeJson(rs.getString("reason"))).append("\",");
                    json.append("\"notes\":\"").append(escapeJson(rs.getString("notes") != null ? rs.getString("notes") : "")).append("\",");
                    json.append("\"disposed_by\":\"").append(escapeJson(rs.getString("disposed_by"))).append("\",");
                    json.append("\"disposed_date\":\"").append(rs.getTimestamp("disposed_date")).append("\"");
                    json.append("}");
                }
                json.append("]");
                response = json.toString();
            } catch (SQLException e) {
                response = "{\"error\":\"" + e.getMessage() + "\"}";
            }
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // ADMIN: ADD PHARMACIST Handler
    // ============================================
    static class AddPharmacistHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "{\"success\":false}";
            
            if ("POST".equals(exchange.getRequestMethod())) {
                try {
                    InputStreamReader isr = new InputStreamReader(exchange.getRequestBody());
                    BufferedReader br = new BufferedReader(isr);
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line);
                    }
                    String body = sb.toString();
                    
                    String name = extractValue(body, "name");
                    String username = extractValue(body, "username");
                    String phone = extractValue(body, "phone");
                    String email = extractValue(body, "email");
                    String password = extractValue(body, "password");
                    String role = extractValue(body, "role");
                    
                    String checkSql = "SELECT username FROM users WHERE username = ?";
                    PreparedStatement checkStmt = dbConnection.prepareStatement(checkSql);
                    checkStmt.setString(1, username);
                    ResultSet rs = checkStmt.executeQuery();
                    
                    if (rs.next()) {
                        response = "{\"success\":false,\"error\":\"Username already exists\"}";
                    } else {
                        String sql = "INSERT INTO users (full_name, username, phone, email, password, role) VALUES (?, ?, ?, ?, ?, ?)";
                        PreparedStatement pstmt = dbConnection.prepareStatement(sql);
                        pstmt.setString(1, name);
                        pstmt.setString(2, username);
                        pstmt.setString(3, phone);
                        pstmt.setString(4, email);
                        pstmt.setString(5, password);
                        pstmt.setString(6, role);
                        int result = pstmt.executeUpdate();
                        
                        if (result > 0) {
                            response = "{\"success\":true}";
                            System.out.println("SUCCESS: New pharmacist added - Username: " + username);
                        }
                    }
                    rs.close();
                    checkStmt.close();
                    
                } catch (Exception e) {
                    response = "{\"success\":false,\"error\":\"" + e.getMessage() + "\"}";
                }
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // Customers Handler
    // ============================================
    static class CustomersHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "[]";
            String path = exchange.getRequestURI().getPath();
            
            if (path.startsWith("/api/customers/") && path.endsWith("/history")) {
                handleCustomerHistory(exchange);
                return;
            }
            
            try {
                String sql = "SELECT customer_id, customer_name, phone, email, DATE(created_at) as created_at FROM customers ORDER BY customer_id DESC";
                Statement stmt = dbConnection.createStatement();
                ResultSet rs = stmt.executeQuery(sql);
                
                StringBuilder json = new StringBuilder("[");
                boolean first = true;
                
                while (rs.next()) {
                    if (!first) json.append(",");
                    first = false;
                    
                    json.append("{");
                    json.append("\"id\":").append(rs.getInt("customer_id")).append(",");
                    json.append("\"name\":\"").append(escapeJson(rs.getString("customer_name"))).append("\",");
                    json.append("\"phone\":\"").append(escapeJson(rs.getString("phone"))).append("\",");
                    json.append("\"email\":\"").append(escapeJson(rs.getString("email") != null ? rs.getString("email") : "")).append("\",");
                    json.append("\"created_at\":\"").append(rs.getString("created_at")).append("\"");
                    json.append("}");
                }
                json.append("]");
                response = json.toString();
                
            } catch (SQLException e) {
                response = "{\"error\":\"" + e.getMessage() + "\"}";
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
        
        private void handleCustomerHistory(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            String[] parts = path.split("/");
            String customerId = parts[3];
            
            String response = "[]";
            
            try {
                String sql = "SELECT s.sale_id, s.invoice_number, DATE(s.sale_date) as sale_date, " +
                             "COUNT(sd.detail_id) as items, s.total_amount " +
                             "FROM sales s " +
                             "LEFT JOIN sales_details sd ON s.sale_id = sd.sale_id " +
                             "WHERE s.customer_id = ? " +
                             "GROUP BY s.sale_id ORDER BY s.sale_date DESC";
                
                PreparedStatement pstmt = dbConnection.prepareStatement(sql);
                pstmt.setInt(1, Integer.parseInt(customerId));
                ResultSet rs = pstmt.executeQuery();
                
                StringBuilder json = new StringBuilder("[");
                boolean first = true;
                
                while (rs.next()) {
                    if (!first) json.append(",");
                    first = false;
                    
                    json.append("{");
                    json.append("\"id\":").append(rs.getInt("sale_id")).append(",");
                    json.append("\"invoice\":\"").append(rs.getString("invoice_number")).append("\",");
                    json.append("\"date\":\"").append(rs.getString("sale_date")).append("\",");
                    json.append("\"items\":").append(rs.getInt("items")).append(",");
                    json.append("\"total\":").append(rs.getDouble("total_amount"));
                    json.append("}");
                }
                json.append("]");
                response = json.toString();
                
            } catch (SQLException e) {
                response = "{\"error\":\"" + e.getMessage() + "\"}";
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // Add Customer Handler
    // ============================================
    static class AddCustomerHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "{\"success\":false}";
            
            if ("POST".equals(exchange.getRequestMethod())) {
                try {
                    InputStreamReader isr = new InputStreamReader(exchange.getRequestBody());
                    BufferedReader br = new BufferedReader(isr);
                    StringBuilder requestBody = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) {
                        requestBody.append(line);
                    }
                    
                    String body = requestBody.toString();
                    String name = extractValue(body, "name");
                    String phone = extractValue(body, "phone");
                    String email = extractValue(body, "email");
                    
                    String sql = "INSERT INTO customers (customer_name, phone, email) VALUES (?, ?, ?)";
                    PreparedStatement pstmt = dbConnection.prepareStatement(sql);
                    pstmt.setString(1, name);
                    pstmt.setString(2, phone);
                    pstmt.setString(3, email);
                    
                    int result = pstmt.executeUpdate();
                    if (result > 0) {
                        response = "{\"success\":true}";
                        System.out.println("SUCCESS: Customer added: " + name);
                    }
                    
                } catch (Exception e) {
                    response = "{\"success\":false,\"error\":\"" + e.getMessage() + "\"}";
                    System.err.println("ERROR: Error adding customer: " + e.getMessage());
                }
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // Add Sale Handler
    // ============================================
    static class AddSaleHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "{\"success\":false}";
            
            if ("POST".equals(exchange.getRequestMethod())) {
                try {
                    InputStreamReader isr = new InputStreamReader(exchange.getRequestBody());
                    BufferedReader br = new BufferedReader(isr);
                    StringBuilder requestBody = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) {
                        requestBody.append(line);
                    }
                    
                    String body = requestBody.toString();
                    
                    int customerId = Integer.parseInt(extractValue(body, "customerId"));
                    int userId = Integer.parseInt(extractValue(body, "userId"));
                    double total = Double.parseDouble(extractValue(body, "total"));
                    String paymentMethod = extractValue(body, "paymentMode");
                    if (paymentMethod.isEmpty()) paymentMethod = "Cash";
                    
                    String invoiceNumber = "INV-" + System.currentTimeMillis();
                    
                    dbConnection.setAutoCommit(false);
                    
                    try {
                        String saleSql = "INSERT INTO sales (invoice_number, customer_id, user_id, total_amount, payment_method) VALUES (?, ?, ?, ?, ?)";
                        PreparedStatement saleStmt = dbConnection.prepareStatement(saleSql, Statement.RETURN_GENERATED_KEYS);
                        saleStmt.setString(1, invoiceNumber);
                        saleStmt.setInt(2, customerId);
                        saleStmt.setInt(3, userId);
                        saleStmt.setDouble(4, total);
                        saleStmt.setString(5, paymentMethod);
                        saleStmt.executeUpdate();
                        
                        ResultSet generatedKeys = saleStmt.getGeneratedKeys();
                        int saleId = 0;
                        if (generatedKeys.next()) {
                            saleId = generatedKeys.getInt(1);
                        }
                        
                        String itemsStr = body.substring(body.indexOf("\"items\":[") + 8, body.lastIndexOf("]"));
                        String[] items = itemsStr.split("\\},\\{");
                        
                        for (String item : items) {
                            item = item.replace("[", "").replace("]", "").replace("{", "").replace("}", "");
                            String[] parts = item.split(",");
                            
                            int batchId = 0;
                            int qty = 0;
                            double price = 0;
                            
                            for (String part : parts) {
                                if (part.contains("batchId")) {
                                    batchId = Integer.parseInt(part.split(":")[1]);
                                } else if (part.contains("qty")) {
                                    qty = Integer.parseInt(part.split(":")[1]);
                                } else if (part.contains("price")) {
                                    price = Double.parseDouble(part.split(":")[1]);
                                }
                            }
                            
                            String detailSql = "INSERT INTO sales_details (sale_id, batch_id, quantity, unit_price, total_price) VALUES (?, ?, ?, ?, ?)";
                            PreparedStatement detailStmt = dbConnection.prepareStatement(detailSql);
                            detailStmt.setInt(1, saleId);
                            detailStmt.setInt(2, batchId);
                            detailStmt.setInt(3, qty);
                            detailStmt.setDouble(4, price);
                            detailStmt.setDouble(5, price * qty);
                            detailStmt.executeUpdate();
                            
                            String updateSql = "UPDATE medicine_batch SET quantity = quantity - ? WHERE batch_id = ?";
                            PreparedStatement updateStmt = dbConnection.prepareStatement(updateSql);
                            updateStmt.setInt(1, qty);
                            updateStmt.setInt(2, batchId);
                            updateStmt.executeUpdate();
                        }
                        
                        dbConnection.commit();
                        response = "{\"success\":true,\"invoice\":\"" + invoiceNumber + "\"}";
                        System.out.println("SUCCESS: Sale completed - Invoice: " + invoiceNumber);
                        System.out.println("  Customer ID: " + customerId);
                        System.out.println("  Total Amount: ₹" + total);
                        System.out.println("  Payment Method: " + paymentMethod);
                        System.out.println("  Items sold: " + items.length);
                        
                    } catch (SQLException e) {
                        dbConnection.rollback();
                        throw e;
                    } finally {
                        dbConnection.setAutoCommit(true);
                    }
                    
                } catch (Exception e) {
                    response = "{\"success\":false,\"error\":\"" + e.getMessage() + "\"}";
                    System.err.println("ERROR: Error processing sale: " + e.getMessage());
                    e.printStackTrace();
                }
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // Today's Sales Handler
    // ============================================
    static class TodaySalesHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "{\"total\":0}";
            
            try {
                String sql = "SELECT COALESCE(SUM(total_amount), 0) as total FROM sales WHERE DATE(sale_date) = CURDATE()";
                Statement stmt = dbConnection.createStatement();
                ResultSet rs = stmt.executeQuery(sql);
                
                if (rs.next()) {
                    double total = rs.getDouble("total");
                    response = "{\"total\":" + total + "}";
                }
                
                rs.close();
                stmt.close();
                
            } catch (SQLException e) {
                response = "{\"error\":\"" + e.getMessage() + "\"}";
                System.err.println("ERROR in TodaySalesHandler: " + e.getMessage());
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // GET ALL SALES Handler
    // ============================================
    static class AllSalesHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "[]";
            
            try {
                String sql = "SELECT s.sale_id, s.invoice_number, DATE(s.sale_date) as sale_date, " +
                             "c.customer_name, COUNT(sd.detail_id) as items, " +
                             "s.total_amount as subtotal, 0 as tax, s.total_amount as total, " +
                             "COALESCE(s.payment_method, 'Cash') as payment_mode " +
                             "FROM sales s " +
                             "LEFT JOIN customers c ON s.customer_id = c.customer_id " +
                             "LEFT JOIN sales_details sd ON s.sale_id = sd.sale_id " +
                             "GROUP BY s.sale_id ORDER BY s.sale_date DESC";
                
                Statement stmt = dbConnection.createStatement();
                ResultSet rs = stmt.executeQuery(sql);
                
                StringBuilder json = new StringBuilder("[");
                boolean first = true;
                
                while (rs.next()) {
                    if (!first) json.append(",");
                    first = false;
                    
                    json.append("{");
                    json.append("\"invoice\":\"").append(escapeJson(rs.getString("invoice_number"))).append("\",");
                    json.append("\"date\":\"").append(rs.getString("sale_date")).append("\",");
                    json.append("\"customer\":\"").append(escapeJson(rs.getString("customer_name") != null ? rs.getString("customer_name") : "Guest")).append("\",");
                    json.append("\"items\":").append(rs.getInt("items")).append(",");
                    json.append("\"subtotal\":").append(rs.getDouble("subtotal")).append(",");
                    json.append("\"tax\":").append(rs.getDouble("tax")).append(",");
                    json.append("\"total\":").append(rs.getDouble("total")).append(",");
                    json.append("\"paymentMode\":\"").append(escapeJson(rs.getString("payment_mode"))).append("\"");
                    json.append("}");
                }
                json.append("]");
                response = json.toString();
                
                rs.close();
                stmt.close();
                
            } catch (SQLException e) {
                response = "{\"error\":\"" + e.getMessage() + "\"}";
                e.printStackTrace();
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // SALES STATS Handler
    // ============================================
    static class SalesStatsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String response = "{\"totalSales\":0,\"totalTransactions\":0,\"averageSale\":0,\"topMedicine\":\"None\"}";
            
            try {
                String statsSql = "SELECT COALESCE(SUM(total_amount),0) as total, COUNT(*) as count FROM sales";
                Statement stmt = dbConnection.createStatement();
                ResultSet rs = stmt.executeQuery(statsSql);
                
                double totalSales = 0;
                int transactions = 0;
                if (rs.next()) {
                    totalSales = rs.getDouble("total");
                    transactions = rs.getInt("count");
                }
                rs.close();
                
                double averageSale = transactions > 0 ? totalSales / transactions : 0;
                
                String topSql = "SELECT m.medicine_name, SUM(sd.quantity) as total_sold " +
                                "FROM sales_details sd " +
                                "JOIN medicine_batch b ON sd.batch_id = b.batch_id " +
                                "JOIN medicine_master m ON b.medicine_id = m.medicine_id " +
                                "GROUP BY m.medicine_id ORDER BY total_sold DESC LIMIT 1";
                rs = stmt.executeQuery(topSql);
                String topMedicine = "None";
                if (rs.next()) {
                    topMedicine = rs.getString("medicine_name");
                }
                rs.close();
                stmt.close();
                
                response = String.format("{\"totalSales\":%.2f,\"totalTransactions\":%d,\"averageSale\":%.2f,\"topMedicine\":\"%s\"}", 
                                         totalSales, transactions, averageSale, escapeJson(topMedicine));
                
            } catch (SQLException e) {
                response = "{\"error\":\"" + e.getMessage() + "\"}";
                e.printStackTrace();
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // SALES RANGE Handler
    // ============================================
    static class SalesRangeHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String query = exchange.getRequestURI().getQuery();
            String fromDate = "";
            String toDate = "";
            
            if (query != null) {
                String[] params = query.split("&");
                for (String param : params) {
                    String[] keyValue = param.split("=");
                    if (keyValue.length == 2) {
                        if (keyValue[0].equals("from")) fromDate = keyValue[1];
                        if (keyValue[0].equals("to")) toDate = keyValue[1];
                    }
                }
            }
            
            String response = "[]";
            
            try {
                String sql = "SELECT s.sale_id, s.invoice_number, DATE(s.sale_date) as sale_date, " +
                             "c.customer_name, COUNT(sd.detail_id) as items, " +
                             "s.total_amount as subtotal, 0 as tax, s.total_amount as total, " +
                             "COALESCE(s.payment_method, 'Cash') as payment_mode " +
                             "FROM sales s " +
                             "LEFT JOIN customers c ON s.customer_id = c.customer_id " +
                             "LEFT JOIN sales_details sd ON s.sale_id = sd.sale_id " +
                             "WHERE 1=1";
                
                if (!fromDate.isEmpty()) {
                    sql += " AND DATE(s.sale_date) >= '" + fromDate + "'";
                }
                if (!toDate.isEmpty()) {
                    sql += " AND DATE(s.sale_date) <= '" + toDate + "'";
                }
                sql += " GROUP BY s.sale_id ORDER BY s.sale_date DESC";
                
                Statement stmt = dbConnection.createStatement();
                ResultSet rs = stmt.executeQuery(sql);
                
                StringBuilder json = new StringBuilder("[");
                boolean first = true;
                
                while (rs.next()) {
                    if (!first) json.append(",");
                    first = false;
                    
                    json.append("{");
                    json.append("\"invoice\":\"").append(escapeJson(rs.getString("invoice_number"))).append("\",");
                    json.append("\"date\":\"").append(rs.getString("sale_date")).append("\",");
                    json.append("\"customer\":\"").append(escapeJson(rs.getString("customer_name") != null ? rs.getString("customer_name") : "Guest")).append("\",");
                    json.append("\"items\":").append(rs.getInt("items")).append(",");
                    json.append("\"subtotal\":").append(rs.getDouble("subtotal")).append(",");
                    json.append("\"tax\":").append(rs.getDouble("tax")).append(",");
                    json.append("\"total\":").append(rs.getDouble("total")).append(",");
                    json.append("\"paymentMode\":\"").append(escapeJson(rs.getString("payment_mode"))).append("\"");
                    json.append("}");
                }
                json.append("]");
                response = json.toString();
                
                rs.close();
                stmt.close();
                
            } catch (SQLException e) {
                response = "{\"error\":\"" + e.getMessage() + "\"}";
                e.printStackTrace();
            }
            
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            exchange.getResponseBody().write(response.getBytes());
            exchange.close();
        }
    }
    
    // ============================================
    // Helper Methods
    // ============================================
    private static String extractValue(String json, String key) {
        try {
            String searchKey = "\"" + key + "\":";
            int startIndex = json.indexOf(searchKey);
            if (startIndex == -1) return "";
            
            startIndex += searchKey.length();
            
            if (json.charAt(startIndex) == '"') {
                startIndex++;
                int endIndex = json.indexOf('"', startIndex);
                return json.substring(startIndex, endIndex);
            } else {
                int endIndex = json.indexOf(',', startIndex);
                if (endIndex == -1) endIndex = json.indexOf('}', startIndex);
                return json.substring(startIndex, endIndex);
            }
        } catch (Exception e) {
            return "";
        }
    }
    
    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}