import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';
export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isSessionValid() ? true : inject(Router).createUrlTree(['/login']);
};
export const guestGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.isSessionValid() ? inject(Router).createUrlTree(['/']) : true;
};