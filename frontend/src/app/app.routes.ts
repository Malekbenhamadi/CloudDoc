import { Routes } from '@angular/router';
import { authGuard, guestGuard } from './core/auth.guards';
import { LoginComponent } from './features/auth/login.component';
import { RegisterComponent } from './features/auth/register.component';
import { DashboardComponent } from './features/dashboard/dashboard.component';
import { DocumentsComponent } from './features/documents/documents.component';
import { ReviewComponent } from './features/review/review.component';
import { AnalyticsComponent } from './features/analytics/analytics.component';
import { AppShellComponent } from './layout/app-shell.component';

export const routes: Routes = [
  { path: 'login', component: LoginComponent, canActivate: [guestGuard], title: 'Sign in · CloudDoc' },
  { path: 'register', component: RegisterComponent, canActivate: [guestGuard], title: 'Create account · CloudDoc' },
  {
    path: '',
    component: AppShellComponent,
    canActivate: [authGuard],
    children: [
      { path: '', component: DashboardComponent, title: 'Overview · CloudDoc' },
      { path: 'documents', component: DocumentsComponent, title: 'Documents · CloudDoc' },
      { path: 'review', component: ReviewComponent, title: 'Review queue · CloudDoc' },
      { path: 'analytics', component: AnalyticsComponent, title: 'Analytics · CloudDoc' }
    ]
  },
  { path: '**', redirectTo: '' }
];