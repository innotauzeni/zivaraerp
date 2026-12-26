import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import { Order, PaymentMethod } from '../core/models';

export interface CoinSettings { enabled: boolean; coinsPerUnit: number; spendFeePercent: number; cashoutFeePercent: number; minCashoutCoins: number; featureCoinsPerDay: number;
  jobCommissionPercent: number; jobCommissionMinCoins: number; }
export interface CoinSale { reference: string; buyer: string; email: string; pack: string | null; coins: number | null; total: number; currency: string; method: string;
  payCurrency: string | null; payAmount: number | null; status: string; createdAt: string; paidAt: string | null; }
export interface CoinSales { sales: CoinSale[]; paidCount: number; paidTotal: number; coinsSold: number; last30: number; pendingCount: number; }
export interface CoinPack { id: number; name: string; coins: number; bonusCoins: number; price: number; active: boolean; sortOrder: number; }
export interface CoinTx { id: number; amount: number; kind: string; reference: string | null; note: string | null; createdAt: string; }
export interface Cashout { id: number; userId: number; userName: string; userEmail: string; coins: number; feeCoins: number; amount: number; method: string; account: string;
  status: 'PENDING' | 'PAID' | 'REJECTED'; note: string | null; createdAt: string; decidedAt: string | null; }
export interface Wallet { total: number; bonus: number; bought: number; earned: number; cashoutable: number; coinsPerUnit: number; currency: string; settings: CoinSettings;
  recent: CoinTx[]; cashouts: Cashout[]; }
export interface RevenueStream { key: string; label: string; explanation: string; total: number; last30: number; }
export interface Revenue { currency: string; streams: RevenueStream[]; total: number; last30: number; months: { month: string; sales: number; coins: number; fees: number; schools: number }[];
  coinsInWallets: number; walletLiability: number; pendingCashouts: number; pendingCashoutAmount: number; platform: boolean; }
export interface Plan { id: number; name: string; description: string | null; monthlyBase: number; pricePerLearner: number; maxUsers: number | null; maxCourses: number | null;
  features: string | null; active: boolean; sortOrder: number; }
export interface Invoice { id: number; schoolId: number; schoolName: string; schoolCode: string; period: string; planName: string; learners: number; amount: number;
  status: 'ISSUED' | 'PAID' | 'VOID'; issuedAt: string; dueAt: string; paidAt: string | null; note: string | null;
  altCurrency: string | null; altRate: number | null; altAmount: number | null; paidCurrency: string | null; paidAmount: number | null; }

@Injectable({ providedIn: 'root' })
export class CoinsApi {
  private api = inject(ApiService);
  wallet() { return this.api.get<Wallet>('/coins/wallet'); }
  packs() { return this.api.get<{ packs: CoinPack[]; settings: CoinSettings; currency: string; rates: Rates; manualMethods: ManualMethod[] }>('/coins/packs', undefined, true); }
  buyManual(id: number, methodId: number, payerReference: string) { return this.api.post<Order>(`/coins/packs/${id}/buy-manual`, { methodId, payerReference }); }
  payerReference(reference: string, payerReference: string) { return this.api.post(`/coins/orders/${reference}/payer-reference`, { payerReference }); }
  setRate(rate: number, altCurrency: string) { return this.api.put<Rates>('/admin/currency', { rate, altCurrency }); }
  rateHistory() { return this.api.get<{ rate: number; setBy: string; at: string }[]>('/admin/currency/history'); }
  methods() { return this.api.get<ManualMethod[]>('/admin/payment-methods'); }
  saveMethod(m: Partial<ManualMethod>) { return m.id ? this.api.put<ManualMethod>(`/admin/payment-methods/${m.id}`, m) : this.api.post<ManualMethod>('/admin/payment-methods', m); }
  pendingPayments() { return this.api.get<PendingPayment[]>('/admin/coins/pending-payments'); }
  confirmPayment(ref: string, note: string) { return this.api.post(`/admin/coins/pending-payments/${ref}/confirm`, { note }); }
  rejectPayment(ref: string, reason: string) { return this.api.post(`/admin/coins/pending-payments/${ref}/reject`, { reason }); }
  buyPack(id: number, method: PaymentMethod, gatewayId: number | null, phone: string | null) { return this.api.post<Order>(`/coins/packs/${id}/buy`, { method, gatewayId, phone }); }
  buyCourse(courseId: number) { return this.api.post<{ coins: number; balance: number }>(`/coins/courses/${courseId}/buy`); }
  tip(teacherId: number, coins: number, note: string) { return this.api.post<{ balance: number }>('/coins/tip', { teacherId, coins, note }); }
  feature(courseId: number, days: number) { return this.api.post<{ featuredUntil: string; coins: number }>(`/coins/courses/${courseId}/feature`, { days }); }
  cashout(coins: number, method: string, account: string) { return this.api.post<Cashout>('/coins/cashouts', { coins, method, account }); }
  // admin
  saveSettings(s: CoinSettings) { return this.api.put<CoinSettings>('/admin/coins/settings', s); }
  allPacks() { return this.api.get<CoinPack[]>('/admin/coins/packs'); }
  savePack(p: Partial<CoinPack>) { return p.id ? this.api.put<CoinPack>(`/admin/coins/packs/${p.id}`, p) : this.api.post<CoinPack>('/admin/coins/packs', p); }
  cashouts(status = '') { return this.api.get<Cashout[]>('/admin/coins/cashouts', { status }); }
  paid(id: number, note: string) { return this.api.post<Cashout>(`/admin/coins/cashouts/${id}/paid`, { note }); }
  reject(id: number, note: string) { return this.api.post<Cashout>(`/admin/coins/cashouts/${id}/reject`, { note }); }
  adjust(email: string, coins: number, note: string) { return this.api.post<{ balance: number }>('/admin/coins/adjust', { email, coins, note }); }
  revenue() { return this.api.get<Revenue>('/admin/revenue'); }
  coinSales(status = '') { return this.api.get<CoinSales>('/admin/coins/sales', status ? { status } : undefined); }
  plans() { return this.api.get<Plan[]>('/platform/plans'); }
  savePlan(p: Partial<Plan>) { return p.id ? this.api.put<Plan>(`/platform/plans/${p.id}`, p) : this.api.post<Plan>('/platform/plans', p); }
  schoolBilling(id: number) { return this.api.get<{ planId: number | null; billingEmail: string | null }>(`/platform/schools/${id}/billing`); }
  assignPlan(id: number, planId: number | null, billingEmail: string) { return this.api.put(`/platform/schools/${id}/plan`, { planId, billingEmail }); }
  invoices(period = '', status = '') { return this.api.get<Invoice[]>('/platform/invoices', { period, status }); }
  generate(period: string) { return this.api.post<Invoice[]>('/platform/invoices/generate', { period }); }
  invoiceStatus(id: number, status: 'paid' | 'void' | 'issued', currency?: string, amount?: string) { return this.api.post(`/platform/invoices/${id}/${status}`, { currency, amount }); }
}

export interface Rates { base: string; alt: string; rate: number; updatedAt: string; updatedBy: string | null; }
export interface ManualMethod { id: number; name: string; kind: 'BANK' | 'CASH' | 'MOBILE' | 'OTHER'; currency: string; accountDetails: string | null; instructions: string | null; active: boolean; sortOrder: number; }
export interface PendingPayment { reference: string; userId: number; userName: string; userEmail: string; pack: string | null; coins: number | null; total: number;
  payCurrency: string | null; payAmount: number | null; method: string | null; payerReference: string | null; createdAt: string; }

export const TX_LABELS: Record<string, string> = {
  PURCHASE: 'Bought coins', BONUS: 'Bonus coins', SPEND_COURSE: 'Bought a course', EARN_SALE: 'Course sold', TIP_SENT: 'Tip sent', TIP_RECEIVED: 'Tip received',
  TICKET: 'Live class ticket', TUTOR_PACKAGE: 'Tutor credits', EARN_TICKET: 'Ticket sold', FEATURE: 'Featured a course', CASHOUT_HOLD: 'Cash-out', CASHOUT_RETURNED: 'Cash-out returned', ADJUST: 'Adjustment',
};
