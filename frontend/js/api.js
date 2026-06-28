const API = {
    baseURL: 'http://localhost:8080/api',
    
    async request(endpoint, options = {}) {
        try {
            const response = await fetch(`${this.baseURL}${endpoint}`, {
                headers: {
                    'Content-Type': 'application/json',
                    ...options.headers
                },
                ...options
            });
            
            if (!response.ok) {
                throw new Error(`HTTP error! status: ${response.status}`);
            }
            
            const data = await response.json();
            return { success: true, data };
            
        } catch (error) {
            console.error('API Error:', error);
            return { success: false, error: error.message };
        }
    },
    
    auth: {
        async login(username, password) {
            return API.request(`/auth/login?username=${username}&password=${password}`);
        },
        
        logout() {
            localStorage.removeItem('user');
            window.location.href = '/';
        }
    },
    
    inventory: {
        async getAll() {
            return API.request('/inventory');
        }
    }
};

const Utils = {
    formatCurrency(amount) {
        return new Intl.NumberFormat('en-IN', {
            style: 'currency',
            currency: 'INR',
            minimumFractionDigits: 2
        }).format(amount);
    },
    
    formatDate(date) {
        return new Date(date).toLocaleDateString('en-IN');
    },
    
    daysUntilExpiry(expiryDate) {
        const today = new Date();
        const expiry = new Date(expiryDate);
        const diffTime = expiry - today;
        return Math.ceil(diffTime / (1000 * 60 * 60 * 24));
    },
    
    getExpiryStatus(expiryDate) {
        const days = this.daysUntilExpiry(expiryDate);
        if (days < 0) return 'expired';
        if (days < 30) return 'expiring-soon';
        return 'good';
    },
    
    checkAuth() {
        const user = localStorage.getItem('user');
        if (!user && !window.location.pathname.includes('index.html')) {
            window.location.href = '/';
        }
        return user ? JSON.parse(user) : null;
    }
};