import { createClient } from "npm:@supabase/supabase-js@2";

const supabase = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  { auth: { persistSession: false, autoRefreshToken: false } },
);

type StorageObject = { bucket: string; path: string };

Deno.serve(async (request) => {
  if (request.method !== "POST") return new Response(null, { status: 405, headers: { Allow: "POST" } });
  const token = request.headers.get("Authorization")?.match(/^Bearer (\S+)$/i)?.[1];
  if (!token) return new Response(null, { status: 401 });

  // Derive the account from the verified token. The request cannot supply a target ID.
  const { data: { user }, error } = await supabase.auth.getUser(token);
  if (error || !user) return new Response(null, { status: 401 });

  try {
    const batchSize = 100;
    for (;;) {
      const result = await supabase.rpc("account_storage_objects", {
        account_id: user.id,
        batch_size: batchSize,
      });
      if (result.error) throw result.error;
      const objects: StorageObject[] = result.data;
      if (objects.length === 0) break;

      const pathsByBucket = new Map<string, string[]>();
      for (const { bucket, path } of objects) {
        const paths = pathsByBucket.get(bucket) ?? [];
        paths.push(path);
        pathsByBucket.set(bucket, paths);
      }
      for (const [bucket, paths] of pathsByBucket) {
        const deletion = await supabase.storage.from(bucket).remove(paths);
        if (deletion.error) throw deletion.error;
        // If a listed object did not disappear, avoid repeatedly processing the same batch.
        if (deletion.data.length === 0) return new Response(null, { status: 503 });
      }
    }

    const deletion = await supabase.rpc("delete_petlog_account", { account_id: user.id });
    if (deletion.error) throw deletion.error;
    return new Response(null, { status: 204 });
  } catch {
    return new Response(null, { status: 503 });
  }
});
