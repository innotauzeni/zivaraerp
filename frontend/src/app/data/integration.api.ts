import { Injectable, inject } from '@angular/core';
import { ApiService } from '../core/api.service';
import {
  CallResult, Connection, ConnectionRequest, ConnectorMetadata, DeliveryStats, DeliveryStatus, Flow, FlowPreview, FlowRequest, FlowRun,
  FlowRunDetail, MappingRule, Page, RunStatus, SampleResult, WebhookDelivery, WebhookDeliveryDetail, WebhookEndpoint, WebhookEndpointRequest,
  WebhookEventInfo, WebhookSecret,
} from '../core/models';

/** Webhooks and no-code connectors (admin). */
@Injectable({ providedIn: 'root' })
export class IntegrationApi {
  private api = inject(ApiService);

  // webhooks
  events() { return this.api.get<WebhookEventInfo[]>('/webhooks/events'); }
  endpoints() { return this.api.get<WebhookEndpoint[]>('/webhooks/endpoints'); }
  createEndpoint(body: WebhookEndpointRequest) { return this.api.post<WebhookSecret>('/webhooks/endpoints', body); }
  updateEndpoint(id: number, body: WebhookEndpointRequest) { return this.api.put<WebhookEndpoint>(`/webhooks/endpoints/${id}`, body); }
  deleteEndpoint(id: number) { return this.api.delete(`/webhooks/endpoints/${id}`); }
  secret(id: number) { return this.api.get<WebhookSecret>(`/webhooks/endpoints/${id}/secret`); }
  rotateSecret(id: number) { return this.api.post<WebhookSecret>(`/webhooks/endpoints/${id}/secret/rotate`); }
  testEndpoint(id: number) { return this.api.post<WebhookDeliveryDetail>(`/webhooks/endpoints/${id}/test`); }
  deliveries(opts: { endpointId?: number | null; status?: DeliveryStatus | ''; event?: string; q?: string; page?: number; size?: number }) {
    return this.api.get<Page<WebhookDelivery>>('/webhooks/deliveries', { ...opts });
  }
  deliveryStats() { return this.api.get<DeliveryStats>('/webhooks/deliveries/stats', undefined, true); }
  delivery(id: number) { return this.api.get<WebhookDeliveryDetail>(`/webhooks/deliveries/${id}`); }
  resend(id: number) { return this.api.post<WebhookDeliveryDetail>(`/webhooks/deliveries/${id}/resend`); }

  // connectors
  metadata() { return this.api.get<ConnectorMetadata>('/connectors/metadata'); }
  connections() { return this.api.get<Connection[]>('/connectors/connections'); }
  saveConnection(body: ConnectionRequest, id?: number) {
    return id ? this.api.put<Connection>(`/connectors/connections/${id}`, body) : this.api.post<Connection>('/connectors/connections', body);
  }
  deleteConnection(id: number) { return this.api.delete(`/connectors/connections/${id}`); }
  testConnection(id: number, path?: string) { return this.api.post<CallResult>(`/connectors/connections/${id}/test${path ? '?path=' + encodeURIComponent(path) : ''}`); }
  flows() { return this.api.get<Flow[]>('/connectors/flows'); }
  flow(id: number) { return this.api.get<Flow>(`/connectors/flows/${id}`); }
  saveFlow(body: FlowRequest, id?: number) {
    return id ? this.api.put<Flow>(`/connectors/flows/${id}`, body) : this.api.post<Flow>('/connectors/flows', body);
  }
  deleteFlow(id: number) { return this.api.delete(`/connectors/flows/${id}`); }
  testFlow(id: number) { return this.api.post<FlowRunDetail>(`/connectors/flows/${id}/test`); }
  runFlow(id: number) { return this.api.post<FlowRunDetail>(`/connectors/flows/${id}/run`); }
  sample(body: { connectionId: number; httpMethod: string; path: string | null; recordsPath: string | null }) {
    return this.api.post<SampleResult>('/connectors/sample', body);
  }
  preview(body: { direction: string; eventType: string | null; path: string | null; bodyMode: string; mapping: MappingRule[]; targetEntity: string | null; sample: unknown }) {
    return this.api.post<FlowPreview>('/connectors/preview', body, true);
  }
  autoMap(targetFields: string[], sourcePaths: string[]) { return this.api.post<MappingRule[]>('/connectors/automap', { targetFields, sourcePaths }); }
  runs(opts: { flowId?: number | null; status?: RunStatus | ''; page?: number; size?: number }) {
    return this.api.get<Page<FlowRun>>('/connectors/runs', { ...opts });
  }
  run(id: number) { return this.api.get<FlowRunDetail>(`/connectors/runs/${id}`); }
}
