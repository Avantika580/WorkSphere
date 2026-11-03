import { useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "../auth";
import { errMsg } from "../hooks";

export default function LoginPage({ mode }: { mode: "login" | "register" }) {
  const { login, register } = useAuth();
  const navigate = useNavigate();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [fullName, setFullName] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const isRegister = mode === "register";

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      if (isRegister) await register(email, password, fullName);
      else await login(email, password);
      navigate("/");
    } catch (err) {
      setError(errMsg(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="center">
      <form className="card auth" onSubmit={submit}>
        <h1>WorkSphere</h1>
        <p className="muted">{isRegister ? "Create your account" : "Sign in to continue"}</p>
        {error && <div className="error" role="alert">{error}</div>}
        {isRegister && (
          <label>Full name
            <input value={fullName} onChange={(e) => setFullName(e.target.value)} required maxLength={100} />
          </label>
        )}
        <label>Email
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required autoComplete="email" />
        </label>
        <label>Password
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} required
                 minLength={isRegister ? 8 : 1} maxLength={72}
                 autoComplete={isRegister ? "new-password" : "current-password"} />
        </label>
        {isRegister && <small className="muted">At least 8 characters.</small>}
        <button className="primary" disabled={busy}>{busy ? "Please wait…" : isRegister ? "Create account" : "Sign in"}</button>
        <p className="muted small">
          {isRegister ? <>Already have an account? <Link to="/login">Sign in</Link></>
                      : <>New here? <Link to="/register">Create an account</Link></>}
        </p>
      </form>
    </div>
  );
}
