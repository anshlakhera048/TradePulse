import { HttpInterceptorFn, HttpErrorResponse } from '@angular/common/http';
import { catchError, throwError } from 'rxjs';

export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      let errorMessage = 'An unexpected error occurred';

      if (error.error instanceof ErrorEvent) {
        // Client-side error
        errorMessage = error.error.message;
      } else {
        // Server-side error
        if (error.error?.message) {
          errorMessage = error.error.message;
        } else if (error.error?.error) {
          errorMessage = error.error.error;
        } else {
          switch (error.status) {
            case 400:
              errorMessage = 'Bad request';
              break;
            case 404:
              errorMessage = 'Resource not found';
              break;
            case 409:
              errorMessage = 'Conflict';
              break;
            case 500:
              errorMessage = 'Internal server error';
              break;
          }
        }
      }

      console.error(`[API Error] ${req.method} ${req.url}: ${error.status} - ${errorMessage}`);
      return throwError(() => ({ status: error.status, message: errorMessage }));
    })
  );
};
