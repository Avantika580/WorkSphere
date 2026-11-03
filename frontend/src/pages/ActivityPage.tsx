import { api } from "../api";
import { useOrg } from "../components/OrgLayout";
import { useAsync, useLiveReload } from "../hooks";

export default function ActivityPage() {
  const { orgId, memberName } = useOrg();
  const log = useAsync(() => api.orgActivity(orgId), [orgId]);
  useLiveReload(orgId, log.reload); // every change is an audit entry

  return (
    <div className="page">
      <h2>Audit log</h2>
      <p className="muted small">Every change is recorded in the same database transaction as the change itself.</p>
      {log.error && <div className="error">{log.error}</div>}
      <table className="table">
        <thead><tr><th>When</th><th>Who</th><th>Action</th><th>Details</th></tr></thead>
        <tbody>
          {log.data?.content.map((a) => (
            <tr key={a.id}>
              <td className="muted small">{new Date(a.createdAt).toLocaleString()}</td>
              <td>{memberName(a.actorId)}</td>
              <td><code>{a.action}</code></td>
              <td className="muted">{a.details}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
