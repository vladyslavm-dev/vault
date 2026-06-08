import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Component } from '@angular/core';
import { By } from '@angular/platform-browser';
import { HashChainViewerComponent, HashChainEntry } from './hash-chain-viewer.component';

@Component({
  standalone: true,
  imports: [HashChainViewerComponent],
  template: `<app-hash-chain-viewer [entries]="entries" [brokenIds]="brokenIds" [verified]="verified" [focusedEntryId]="focusedEntryId" />`,
})
class TestHostComponent {
  entries: HashChainEntry[] = [];
  brokenIds = new Set<string>();
  verified = false;
  focusedEntryId: string | null = null;
}

describe('HashChainViewerComponent', () => {
  let host: TestHostComponent;
  let fixture: ComponentFixture<TestHostComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TestHostComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(TestHostComponent);
    host = fixture.componentInstance;
  });

  it('renders nothing when entries array is empty', () => {
    host.entries = [];
    fixture.detectChanges();

    const nodes = fixture.debugElement.queryAll(By.css('.chain-node'));
    expect(nodes.length).toBe(0);
  });

  it('renders correct number of chain nodes', () => {
    host.entries = [
      { id: '1', hash: 'abc123def456', action: 'CREATED', createdAt: '2026-01-01' },
      { id: '2', hash: 'def456abc123', action: 'UPDATED', createdAt: '2026-01-02' },
    ];
    fixture.detectChanges();

    const nodes = fixture.debugElement.queryAll(By.css('.chain-node'));
    expect(nodes.length).toBe(2);
  });

  it('displays pending icon when not yet verified', () => {
    host.entries = [
      { id: '1', hash: 'abc123def456', action: 'CREATED', createdAt: '2026-01-01' },
    ];
    host.verified = false;
    fixture.detectChanges();

    const icon = fixture.debugElement.query(By.css('.pending-icon'));
    expect(icon).toBeTruthy();
    expect(icon.nativeElement.textContent.trim()).toBe('radio_button_unchecked');
  });

  it('displays check_circle icon for valid entries after verification', () => {
    host.entries = [
      { id: '1', hash: 'abc123def456', action: 'CREATED', createdAt: '2026-01-01' },
    ];
    host.verified = true;
    host.brokenIds = new Set<string>();
    fixture.detectChanges();

    const icon = fixture.debugElement.query(By.css('.valid-icon'));
    expect(icon).toBeTruthy();
    expect(icon.nativeElement.textContent.trim()).toBe('check_circle');
  });

  it('displays error icon and INTEGRITY ERROR for broken entries', () => {
    host.entries = [
      { id: '1', hash: 'TAMPERED_0000000', action: 'UPDATED', createdAt: '2026-01-01' },
    ];
    host.verified = true;
    host.brokenIds = new Set(['1']);
    fixture.detectChanges();

    const errorIcon = fixture.debugElement.query(By.css('.invalid-icon'));
    expect(errorIcon).toBeTruthy();
    expect(errorIcon.nativeElement.textContent.trim()).toBe('error');

    const errorLabel = fixture.debugElement.query(By.css('.integrity-error'));
    expect(errorLabel).toBeTruthy();
  });

  it('adds "invalid" class to nodes with broken entries', () => {
    host.entries = [
      { id: '1', hash: 'abc123def456', action: 'CREATED', createdAt: '2026-01-01' },
      { id: '2', hash: 'TAMPERED', action: 'UPDATED', createdAt: '2026-01-02' },
    ];
    host.verified = true;
    host.brokenIds = new Set(['2']);
    fixture.detectChanges();

    const nodes = fixture.debugElement.queryAll(By.css('.chain-node'));
    expect(nodes[0].classes['invalid']).toBeFalsy();
    expect(nodes[1].classes['invalid']).toBeTruthy();
  });

  it('renders chain-line between entries (but not after last)', () => {
    host.entries = [
      { id: '1', hash: 'aaaa', action: 'CREATED', createdAt: '2026-01-01' },
      { id: '2', hash: 'bbbb', action: 'UPDATED', createdAt: '2026-01-02' },
      { id: '3', hash: 'cccc', action: 'DELETED', createdAt: '2026-01-03' },
    ];
    fixture.detectChanges();

    const lines = fixture.debugElement.queryAll(By.css('.chain-line'));
    expect(lines.length).toBe(2);
  });

  it('marks chain-line as broken for broken entries', () => {
    host.entries = [
      { id: '1', hash: 'aaaa', action: 'CREATED', createdAt: '2026-01-01' },
      { id: '2', hash: 'bbbb', action: 'UPDATED', createdAt: '2026-01-02' },
    ];
    host.verified = true;
    host.brokenIds = new Set(['1']);
    fixture.detectChanges();

    const brokenLines = fixture.debugElement.queryAll(By.css('.chain-line.broken'));
    expect(brokenLines.length).toBe(1);
  });

  it('marks chain-line as pending while verification has not run', () => {
    host.entries = [
      { id: '1', hash: 'aaaa', action: 'CREATED', createdAt: '2026-01-01' },
      { id: '2', hash: 'bbbb', action: 'UPDATED', createdAt: '2026-01-02' },
    ];
    host.verified = false;
    fixture.detectChanges();

    const pendingLine = fixture.debugElement.query(By.css('.chain-line.pending'));
    expect(pendingLine).toBeTruthy();
  });

  it('truncateHash shortens long hashes', () => {
    const component = fixture.debugElement.query(
      By.directive(HashChainViewerComponent),
    ).componentInstance;

    expect(component.truncateHash('abcdefghijklmnopqrstuvwxyz')).toBe('abcdefgh...stuvwxyz');
  });

  it('truncateHash preserves short hashes', () => {
    const component = fixture.debugElement.query(
      By.directive(HashChainViewerComponent),
    ).componentInstance;

    expect(component.truncateHash('short')).toBe('short');
  });

  it('displays the action text for each entry', () => {
    host.entries = [
      { id: '1', hash: 'abc', action: 'TRANSFER_INITIATED', createdAt: '2026-01-01' },
    ];
    fixture.detectChanges();

    const actionEl = fixture.debugElement.query(By.css('.chain-action'));
    expect(actionEl.nativeElement.textContent.trim()).toBe('TRANSFER_INITIATED');
  });

  it('applies gold focus class on focused chain node', async () => {
    host.entries = [
      { id: '1', hash: 'aaaa', action: 'CREATED', createdAt: '2026-01-01' },
      { id: '2', hash: 'bbbb', action: 'UPDATED', createdAt: '2026-01-02' },
    ];
    host.focusedEntryId = '2';
    fixture.detectChanges();
    await new Promise((resolve) => setTimeout(resolve, 20));
    fixture.detectChanges();

    const focused = fixture.debugElement.query(By.css('.chain-node[data-entry-id="2"]'));
    expect(focused.nativeElement.classList.contains('glass-focus')).toBeTrue();
  });
});
