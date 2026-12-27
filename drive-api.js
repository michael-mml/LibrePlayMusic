const DRIVE_API = "https://www.googleapis.com/drive/v3";
const DRIVE_UPLOAD_API = "https://www.googleapis.com/upload/drive/v3";

export function getDriveApiUrl(path, upload = false) {
  return `${upload ? DRIVE_UPLOAD_API : DRIVE_API}${path}`;
}
