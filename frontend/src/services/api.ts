import type { ApiErrorResponse, HealthStatus, ScanHistoryItem, ScanResponse } from '../types';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '';

/**
 * Custom Error class that retains API error codes and messages from the backend.
 */
export class DataMapApiError extends Error {
  code: string;
  status: number;

  constructor(code: string, message: string, status: number) {
    super(message);
    this.name = 'DataMapApiError';
    this.code = code;
    this.status = status;
  }
}

/**
 * Parses JSON error responses or returns a friendly fallback.
 */
async function parseErrorResponse(response: Response): Promise<DataMapApiError> {
  const status = response.status;
  try {
    const errorJson = (await response.json()) as ApiErrorResponse;
    if (errorJson && errorJson.error && errorJson.message) {
      return new DataMapApiError(errorJson.error, errorJson.message, status);
    }
  } catch {
    // Response was not JSON
  }

  let code = 'INTERNAL_ERROR';
  let message = `Request failed with status ${status}`;

  if (status === 413) {
    code = 'FILE_TOO_LARGE';
    message = 'File exceeds the 10 MB limit.';
  } else if (status === 404) {
    message = 'Requested API endpoint was not found.';
  } else if (status >= 500) {
    message = 'A backend server error occurred. Please verify PostgreSQL and Spring Boot are running.';
  }

  return new DataMapApiError(code, message, status);
}

/**
 * Health check endpoint: GET /api/health
 */
export async function checkBackendHealth(): Promise<HealthStatus> {
  const url = `${API_BASE_URL}/api/health`;
  const response = await fetch(url, {
    method: 'GET',
    headers: { Accept: 'application/json' },
  });

  if (!response.ok) {
    throw await parseErrorResponse(response);
  }

  return response.json();
}

/**
 * Upload and Scan endpoint: POST /api/scans
 * Accepts multipart/form-data with field 'file'
 */
export async function uploadAndScanFile(
  file: File,
  onProgress?: (progress: number) => void
): Promise<ScanResponse> {
  const url = `${API_BASE_URL}/api/scans`;
  const formData = new FormData();
  formData.append('file', file);

  // Use XMLHttpRequest when progress tracking is needed, else standard fetch
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open('POST', url);
    xhr.setRequestHeader('Accept', 'application/json');

    if (xhr.upload && onProgress) {
      xhr.upload.onprogress = (event) => {
        if (event.lengthComputable) {
          const percentComplete = Math.round((event.loaded / event.total) * 100);
          onProgress(percentComplete);
        }
      };
    }

    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        try {
          const data = JSON.parse(xhr.responseText) as ScanResponse;
          resolve(data);
        } catch {
          reject(new DataMapApiError('PARSE_FAILED', 'Failed to parse server scan response', xhr.status));
        }
      } else {
        try {
          const errData = JSON.parse(xhr.responseText) as ApiErrorResponse;
          reject(new DataMapApiError(errData.error || 'SERVER_ERROR', errData.message || 'Server error', xhr.status));
        } catch {
          reject(new DataMapApiError('SERVER_ERROR', xhr.statusText || 'Upload failed', xhr.status));
        }
      }
    };

    xhr.onerror = () => {
      reject(new DataMapApiError('NETWORK_ERROR', 'Network connection error. Is the backend running on port 8080?', 0));
    };

    xhr.send(formData);
  });
}

/**
 * Mask Selected Columns endpoint: POST /api/mask
 * Accepts multipart/form-data with 'file' and 'columns' (e.g. "[0,2]")
 * Returns downloadable binary Blob and extracted filename.
 */
export async function maskAndDownloadFile(
  file: File,
  columnIndexes: number[]
): Promise<{ blob: Blob; filename: string }> {
  const url = `${API_BASE_URL}/api/mask`;
  const formData = new FormData();
  formData.append('file', file);
  // Send JSON string representation of zero-based column indices: e.g. "[0, 2]"
  formData.append('columns', JSON.stringify(columnIndexes));

  const response = await fetch(url, {
    method: 'POST',
    body: formData,
  });

  if (!response.ok) {
    throw await parseErrorResponse(response);
  }

  // Extract filename from Content-Disposition header if available
  let filename = `masked_${file.name}`;
  const disposition = response.headers.get('Content-Disposition');
  if (disposition) {
    const match = disposition.match(/filename="?([^";]+)"?/i);
    if (match && match[1]) {
      filename = match[1].trim();
    }
  }

  const blob = await response.blob();
  return { blob, filename };
}

/**
 * Scan History endpoint: GET /api/scans
 * Returns metadata-only list of previous scans
 */
export async function fetchScanHistory(): Promise<ScanHistoryItem[]> {
  const url = `${API_BASE_URL}/api/scans`;
  const response = await fetch(url, {
    method: 'GET',
    headers: { Accept: 'application/json' },
  });

  if (!response.ok) {
    throw await parseErrorResponse(response);
  }

  return response.json();
}
