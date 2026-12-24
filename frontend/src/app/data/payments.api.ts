import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import { GatewayPreset, GatewayTestResult, PaymentGatewayInfo } from '../core/models';

/** Admin: payment gateways. */
@Injectable({ providedIn: 'root' })
export class PaymentsApi {
  private api = inject(ApiService);
  gateways() { return this.api.get<PaymentGatewayInfo[]>('/admin/payment-gateways'); }
  presets() { return this.api.get<GatewayPreset[]>('/admin/payment-gateways/presets'); }
  save(body: unknown, id?: number) {
    return id ? this.api.put<PaymentGatewayInfo>(`/admin/payment-gateways/${id}`, body) : this.api.post<PaymentGatewayInfo>('/admin/payment-gateways', body);
  }
  remove(id: number) { return this.api.delete(`/admin/payment-gateways/${id}`); }
  test(id: number, body: { amount: number; phone: string | null; email: string | null }) {
    return this.api.post<GatewayTestResult>(`/admin/payment-gateways/${id}/test`, body);
  }
}
