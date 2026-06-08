import { TestBed } from '@angular/core/testing';
import { Client, IMessage, StompSubscription } from '@stomp/stompjs';

import { WebSocketService } from './websocket.service';

describe('WebSocketService', () => {
  let service: WebSocketService;
  let subscribeSpy: jasmine.Spy;
  let activateSpy: jasmine.Spy;
  let deactivateSpy: jasmine.Spy;
  let unsubscribeSpy: jasmine.Spy;

  beforeEach(() => {
    subscribeSpy = spyOn(Client.prototype, 'subscribe').and.callFake(function (
      this: Client,
      _topic: string,
      _callback: (message: IMessage) => void,
    ): StompSubscription {
      return { id: 'sub-1', unsubscribe: unsubscribeSpy } as unknown as StompSubscription;
    });
    activateSpy = spyOn(Client.prototype, 'activate').and.stub();
    deactivateSpy = spyOn(Client.prototype, 'deactivate').and.stub();
    unsubscribeSpy = jasmine.createSpy('unsubscribe');

    TestBed.configureTestingModule({
      providers: [WebSocketService],
    });

    service = TestBed.inject(WebSocketService);
  });

  afterEach(() => {
    (service as any).client = null;
  });

  it('connects once and wires all workspace topics on connect', () => {
    spyOn(service, 'subscribe').and.callThrough();

    service.connect('ws-1');

    const client = (service as any).client as Client;
    Object.defineProperty(client, 'connected', { configurable: true, value: true });
    client.onConnect({} as never);

    expect(activateSpy).toHaveBeenCalledTimes(1);
    expect(service.isConnected()).toBeTrue();
    expect(service.subscribe).toHaveBeenCalledWith('/topic/approvals/ws-1', jasmine.any(Function));
    expect(service.subscribe).toHaveBeenCalledWith('/topic/transfers/ws-1', jasmine.any(Function));
    expect(service.subscribe).toHaveBeenCalledWith('/topic/audit/ws-1', jasmine.any(Function));
    expect(service.subscribe).toHaveBeenCalledWith('/topic/notifications/ws-1', jasmine.any(Function));

    service.connect('ws-1');
    expect(activateSpy).toHaveBeenCalledTimes(1);
  });

  it('disconnect unsubscribes all topics and resets connection state', () => {
    const subscriptions = new Map<string, StompSubscription>([
      ['a', { id: 'a', unsubscribe: unsubscribeSpy } as unknown as StompSubscription],
      ['b', { id: 'b', unsubscribe: unsubscribeSpy } as unknown as StompSubscription],
    ]);
    (service as any).subscriptions = subscriptions;
    (service as any).client = { deactivate: deactivateSpy } as Partial<Client>;
    service.isConnected.set(true);

    service.disconnect();

    expect(unsubscribeSpy).toHaveBeenCalledTimes(2);
    expect(deactivateSpy).toHaveBeenCalled();
    expect(service.isConnected()).toBeFalse();
    expect(((service as any).subscriptions as Map<string, StompSubscription>).size).toBe(0);
  });

  it('subscribe ignores disconnected clients and duplicate topics', () => {
    const warnSpy = spyOn(console, 'warn');
    (service as any).client = null;

    service.subscribe('/topic/approvals/ws-1', () => undefined);
    expect(warnSpy).toHaveBeenCalled();
    expect(subscribeSpy).not.toHaveBeenCalled();

    const callback = jasmine.createSpy('callback');
    const client = new Client({ brokerURL: '/backend/ws' });
    Object.defineProperty(client, 'connected', { configurable: true, value: true });
    subscribeSpy.and.returnValue(
      { id: 'sub-dup', unsubscribe: unsubscribeSpy } as unknown as StompSubscription,
    );
    (service as any).client = client;

    service.subscribe('/topic/approvals/ws-1', callback);
    expect(subscribeSpy).toHaveBeenCalledTimes(1);
    service.subscribe('/topic/approvals/ws-1', callback);
    expect(subscribeSpy).toHaveBeenCalledTimes(1);
  });

  it('subscribe handles empty payloads and invalid json safely', () => {
    const callback = jasmine.createSpy('callback');
    const warnSpy = spyOn(console, 'warn');
    let messageHandler: ((message: IMessage) => void) | undefined;

    const client = new Client({ brokerURL: '/backend/ws' });
    Object.defineProperty(client, 'connected', { configurable: true, value: true });
    subscribeSpy.and.callFake((
      _topic: string,
      handler: (message: IMessage) => void,
    ): StompSubscription => {
      messageHandler = handler;
      return { id: 'sub-2', unsubscribe: unsubscribeSpy } as unknown as StompSubscription;
    });
    (service as any).client = client;

    service.subscribe('/topic/audit/ws-1', callback);
    expect(messageHandler).toBeDefined();
    messageHandler!({ body: '   ' } as IMessage);
    expect(callback).toHaveBeenCalledWith({});

    messageHandler!({ body: '{broken' } as IMessage);
    expect(warnSpy).toHaveBeenCalled();
  });

  it('subscribe parses payload json and connect error handlers update signals', () => {
    const callback = jasmine.createSpy('callback');
    let messageHandler: ((message: IMessage) => void) | undefined;
    const client = new Client({ brokerURL: '/backend/ws' });
    Object.defineProperty(client, 'connected', { configurable: true, value: true });
    subscribeSpy.and.callFake((
      _topic: string,
      handler: (message: IMessage) => void,
    ): StompSubscription => {
      messageHandler = handler;
      return { id: 'sub-3', unsubscribe: unsubscribeSpy } as unknown as StompSubscription;
    });
    (service as any).client = client;

    service.subscribe('/topic/notifications/ws-1', callback);
    expect(messageHandler).toBeDefined();
    messageHandler!({ body: '{"id":"n-1"}' } as IMessage);
    expect(callback).toHaveBeenCalledWith({ id: 'n-1' });

    (service as any).client = null;
    const errorSpy = spyOn(console, 'error');
    service.connect('ws-1');
    const connectedClient = (service as any).client as Client;
    Object.defineProperty(connectedClient, 'connected', { configurable: true, value: true });
    connectedClient.onConnect({} as never);
    connectedClient.onDisconnect({} as never);
    expect(service.isConnected()).toBeFalse();
    connectedClient.onStompError({ headers: { message: 'boom' } } as never);
    expect(errorSpy).toHaveBeenCalled();
    expect(service.isConnected()).toBeFalse();
  });
});
