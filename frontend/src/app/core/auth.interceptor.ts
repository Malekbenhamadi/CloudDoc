import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const auth = inject(AuthService);
  const isBackendRequest =
    request.url.startsWith('/_api/') ||
    request.url.startsWith('/api/');
  const token = isBackendRequest ? auth.token() : null;
  const outgoing = token ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : request;
  return next(outgoing).pipe(catchError(error => {
    if (error.status === 401 && isBackendRequest) auth.clear();
    return throwError(() => error);
  }));
};