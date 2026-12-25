import { Injectable, computed, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../environments/environment';
import { AuthResponse, UserProfile } from './models';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly tokenState = signal<string | null>(null);
  private readonly profileState = signal<UserProfile | null>(null);
  private expiresAt = 0;
  readonly token = this.tokenState.asReadonly();
  readonly profile = this.profileState.asReadonly();
  readonly isAuthenticated = computed(() => !!this.tokenState() && Date.now() < this.expiresAt);
  readonly activeMembership = computed(() => this.profileState()?.memberships?.[0] ?? null);

  constructor(private readonly http: HttpClient) {}

  async login(email: string, password: string): Promise<void> {
    const response = await firstValueFrom(this.http.post<AuthResponse>(`${environment.api.identity}/api/v1/auth/login`, { email, password }));
    await this.establishSession(response);
  }

  async register(email: string, password: string, companyName: string): Promise<void> {
    const response = await firstValueFrom(this.http.post<AuthResponse>(`${environment.api.identity}/api/v1/auth/register`, { email, password, companyName }));
    await this.establishSession(response);
  }

  private async establishSession(response: AuthResponse): Promise<void> {
    this.tokenState.set(response.accessToken);
    this.expiresAt = Date.now() + response.expiresIn * 1000;
    try {
      const profile = await firstValueFrom(this.http.get<UserProfile>(`${environment.api.identity}/api/v1/users/me`));
      this.profileState.set(profile);
    } catch (error) {
      this.clear();
      throw error;
    }
  }

  clear(): void {
    this.tokenState.set(null);
    this.profileState.set(null);
    this.expiresAt = 0;
  }

  hasRole(roles: string[]): boolean {
    const membership = this.activeMembership();
    return !!membership && roles.includes(membership.role);
  }

  isSessionValid(): boolean { return !!this.tokenState() && Date.now() < this.expiresAt; }\n\n  get isExpired(): boolean {
    return !!this.tokenState() && Date.now() >= this.expiresAt;
  }
}