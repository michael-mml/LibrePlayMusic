import assert from "node:assert/strict";
import test from "node:test";
import { getDriveApiUrl } from "./drive-api.js";

test("builds the resumable upload URL from the upload API root", () => {
  assert.equal(
    getDriveApiUrl("/files?uploadType=resumable", true),
    "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable"
  );
});

test("builds regular Drive API URLs without changing their root", () => {
  assert.equal(
    getDriveApiUrl("/files?fields=id"),
    "https://www.googleapis.com/drive/v3/files?fields=id"
  );
});
