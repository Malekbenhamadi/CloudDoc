import { Component, inject } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../core/auth.service';

@Component({
  selector:'cd-app-shell', standalone:true, imports:[RouterOutlet,RouterLink,RouterLinkActive],
  template:`
  <div class="app-frame">
    <aside class="sidebar">
      <a class="brand" routerLink="/"><span class="brand-mark"><svg viewBox="0 0 32 32" aria-hidden="true"><path d="M8 4.8h10.5L25 11v16.2H8z" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/><path d="M18 5v6h6M12 17h9M12 21h6" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg></span><span>cloud<span class="brand-light">doc</span></span></a>
      <div class="workspace-label">WORKSPACE</div>
      <nav class="side-nav">
        <a routerLink="/" routerLinkActive="active" [routerLinkActiveOptions]="{exact:true}"><span class="nav-icon">◫</span> Overview</a>
        <a routerLink="/documents" routerLinkActive="active"><span class="nav-icon">▤</span> Documents</a>
        <a routerLink="/review" routerLinkActive="active"><span class="nav-icon">◎</span> Review queue</a>
        <a routerLink="/analytics" routerLinkActive="active"><span class="nav-icon">⌁</span> Analytics</a>
      </nav>
      <div class="sidebar-bottom">
        <div class="secure-card"><span class="secure-icon">✳</span><div><strong>Secure by design</strong><small>Your documents stay protected</small></div></div>
        <button class="profile-button" (click)="logout()"><span class="avatar">{{ initials }}</span><span class="profile-meta"><strong>{{ email }}</strong><small>{{ role }}</small></span><span class="logout-mark">↗</span></button>
      </div>
    </aside>
    <main class="main-area">
      <header class="topbar"><div class="breadcrumb"><span>Workspace</span><span class="crumb-slash">/</span><strong>{{ pageName }}</strong></div><div class="topbar-right"><span class="system-dot"></span><span class="system-label">All systems operational</span><span class="topbar-divider"></span><span class="topbar-date">{{ today }}</span><span class="avatar avatar-small">{{ initials }}</span></div></header>
      <section class="page-content"><router-outlet /></section>
      <footer class="app-footer"><span>© 2026 CloudDoc</span><span>Document intelligence, made clear.</span></footer>
    </main>
  </div>`
})
export class AppShellComponent {
  private readonly auth=inject(AuthService); private readonly router=inject(Router);
  get email(){return this.auth.profile()?.email ?? 'Account';}
  get role(){return this.auth.activeMembership()?.role?.replace('_',' ') ?? 'Member';}
  get initials(){return (this.email.split('@')[0].slice(0,2) || 'CD').toUpperCase();}
  get today(){return new Intl.DateTimeFormat('en',{weekday:'short',month:'short',day:'numeric'}).format(new Date());}
  get pageName(){const p=this.router.url.split('?')[0];return p.includes('documents')?'Documents':p.includes('review')?'Review queue':p.includes('analytics')?'Analytics':'Overview';}
  logout(){this.auth.clear();void this.router.navigate(['/login']);}
}