import { Injectable, signal } from '@angular/core';
import { Client, IMessage, StompSubscription } from '@stomp/stompjs';
import { environment } from '../../../environments/environment';

@Injectable({ providedIn: 'root' })
export class WebSocketService {
  private client: Client | null = null;
  private subscriptions = new Map<string, StompSubscription>();

  readonly isConnected = signal(false);

  readonly approvalEvent = signal(0);
  readonly transferEvent = signal(0);
  readonly auditEvent = signal(0);
  readonly notificationEvent = signal(0);

  connect(workspaceId: string): void {
    if (this.client?.connected) {
      return;
    }

    this.client = new Client({
      brokerURL: environment.wsUrl,
      reconnectDelay: 5000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      onConnect: () => {
        this.isConnected.set(true);
        this.subscribe(`/topic/approvals/${workspaceId}`, () => this.approvalEvent.update(v => v + 1));
        this.subscribe(`/topic/transfers/${workspaceId}`, () => this.transferEvent.update(v => v + 1));
        this.subscribe(`/topic/audit/${workspaceId}`, () => this.auditEvent.update(v => v + 1));
        this.subscribe(`/topic/notifications/${workspaceId}`, () => this.notificationEvent.update(v => v + 1));
      },
      onDisconnect: () => this.isConnected.set(false),
      onStompError: (frame) => {
        console.error('STOMP error:', frame.headers['message']);
        this.isConnected.set(false);
      },
    });

    this.client.activate();
  }

  disconnect(): void {
    this.subscriptions.forEach((sub) => sub.unsubscribe());
    this.subscriptions.clear();
    this.client?.deactivate();
    this.isConnected.set(false);
  }

  subscribe<T>(topic: string, callback: (payload: T) => void): void {
    if (!this.client?.connected) {
      console.warn('WebSocket not connected, cannot subscribe to', topic);
      return;
    }

    // Avoid duplicate subscriptions
    if (this.subscriptions.has(topic)) {
      return;
    }

    const sub = this.client.subscribe(topic, (message: IMessage) => {
      if (!message.body || message.body.trim().length === 0) {
        callback({} as T);
        return;
      }

      try {
        const parsed = JSON.parse(message.body) as T;
        callback(parsed);
      } catch (error) {
        console.warn('WebSocket payload parse failed for topic', topic, error);
      }
    });

    this.subscriptions.set(topic, sub);
  }
}
