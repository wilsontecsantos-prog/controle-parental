const demoDevices = [
  { id: "demo-1", name: "Celular do Filho", online: true, battery: 76, locationLabel: "Em casa", usageMinutes: 151, alerts: 0 },
  { id: "demo-2", name: "Celular da Filha", online: false, battery: 54, locationLabel: "Escola", usageMinutes: 108, alerts: 1 }
];

const elements = {
  grid: document.querySelector("#deviceGrid"),
  empty: document.querySelector("#emptyState"),
  deviceCount: document.querySelector("#deviceCount"),
  onlineCount: document.querySelector("#onlineCount"),
  alertCount: document.querySelector("#alertCount"),
  updated: document.querySelector("#lastUpdate"),
  badge: document.querySelector("#modeBadge"),
  invite: document.querySelector("#inviteButton"),
  login: document.querySelector("#loginButton"),
  logout: document.querySelector("#logoutButton"),
  dialog: document.querySelector("#loginDialog"),
  form: document.querySelector("#loginForm"),
  error: document.querySelector("#loginError"),
  resetPassword: document.querySelector("#resetPasswordButton"),
  inviteDialog: document.querySelector("#inviteDialog"),
  inviteForm: document.querySelector("#inviteForm"),
  inviteCode: document.querySelector("#inviteCode"),
  inviteError: document.querySelector("#inviteError")
};

function formatUsage(minutes = 0) {
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  return `${hours}h ${String(rest).padStart(2, "0")}min`;
}

function safeText(value, fallback = "Não informado") {
  return typeof value === "string" && value.trim() ? value : fallback;
}

function deviceCard(device) {
  const article = document.createElement("article");
  article.className = "device";

  const header = document.createElement("div");
  header.className = "device-header";
  const title = document.createElement("h3");
  title.textContent = safeText(device.name, "Dispositivo");
  const status = document.createElement("span");
  status.className = `status${device.online ? " online" : ""}`;
  status.textContent = device.online ? "Online" : "Offline";
  header.append(title, status);

  const metrics = document.createElement("div");
  metrics.className = "metrics";
  const values = [
    ["Localização", safeText(device.locationLabel)],
    ["Bateria", `${Number.isFinite(device.battery) ? device.battery : 0}%`],
    ["Uso hoje", formatUsage(device.usageMinutes)],
    ["Alertas", String(device.alerts ?? 0)]
  ];
  for (const [label, value] of values) {
    const item = document.createElement("div");
    item.className = "metric";
    const caption = document.createElement("span");
    caption.textContent = label;
    const strong = document.createElement("strong");
    strong.textContent = value;
    item.append(caption, strong);
    metrics.append(item);
  }

  article.append(header, metrics);
  return article;
}

function render(devices) {
  elements.grid.replaceChildren(...devices.map(deviceCard));
  elements.empty.classList.toggle("hidden", devices.length > 0);
  elements.deviceCount.textContent = devices.length;
  elements.onlineCount.textContent = devices.filter((item) => item.online).length;
  elements.alertCount.textContent = devices.reduce((sum, item) => sum + Number(item.alerts ?? 0), 0);
  elements.updated.textContent = `Atualizado às ${new Date().toLocaleTimeString("pt-BR", { hour: "2-digit", minute: "2-digit" })}`;
}

function setAuthenticated(authenticated) {
  elements.login.classList.toggle("hidden", authenticated);
  elements.logout.classList.toggle("hidden", !authenticated);
  elements.invite.classList.toggle("hidden", !authenticated);
  elements.badge.textContent = authenticated ? "Conectado ao Firebase" : "Modo demonstração";
}

elements.login.addEventListener("click", () => elements.dialog.showModal());
document.querySelectorAll("[data-close-dialog]").forEach((button) => {
  button.addEventListener("click", () => button.closest("dialog")?.close());
});
elements.invite.addEventListener("click", () => {
  elements.inviteCode.classList.add("hidden");
  elements.inviteCode.textContent = "";
  elements.inviteError.textContent = "";
  elements.inviteDialog.showModal();
});
render(demoDevices);
setAuthenticated(false);

async function startFirebase() {
  let firebaseConfig;
  try {
    ({ firebaseConfig } = await import("./firebase-config.js"));
  } catch {
    return;
  }

  const [{ initializeApp }, authModule, firestoreModule] = await Promise.all([
    import("https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js"),
    import("https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js"),
    import("https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js")
  ]);
  const app = initializeApp(firebaseConfig);
  const auth = authModule.getAuth(app);
  const db = firestoreModule.getFirestore(app);
  let unsubscribe = null;

  authModule.onAuthStateChanged(auth, (user) => {
    unsubscribe?.();
    unsubscribe = null;
    setAuthenticated(Boolean(user));
    if (!user) {
      render(demoDevices);
      return;
    }
    const devicesQuery = firestoreModule.query(
      firestoreModule.collection(db, "users", user.uid, "devices"),
      firestoreModule.orderBy("name")
    );
    unsubscribe = firestoreModule.onSnapshot(devicesQuery, (snapshot) => {
      render(snapshot.docs.map((doc) => ({ id: doc.id, ...doc.data() })));
    }, (error) => {
      elements.error.textContent = `Não foi possível carregar os dispositivos: ${error.message}`;
      render([]);
    });
  });

  elements.form.addEventListener("submit", async (event) => {
    event.preventDefault();
    elements.error.textContent = "";
    elements.error.classList.remove("success");
    try {
      await authModule.signInWithEmailAndPassword(
        auth,
        document.querySelector("#email").value,
        document.querySelector("#password").value
      );
      elements.form.reset();
      elements.dialog.close();
    } catch (error) {
      const messages = {
        "auth/invalid-credential": "E-mail ou senha inválidos.",
        "auth/invalid-email": "Informe um endereço de e-mail válido.",
        "auth/too-many-requests": "Muitas tentativas. Aguarde alguns minutos ou redefina a senha.",
        "auth/network-request-failed": "Falha de conexão. Confira sua internet e tente novamente.",
        "auth/unauthorized-domain": "Este endereço ainda não foi autorizado no Firebase."
      };
      elements.error.textContent = messages[error.code] ?? "Não foi possível entrar. Tente novamente.";
    }
  });

  elements.resetPassword.addEventListener("click", async () => {
    const email = document.querySelector("#email").value.trim();
    elements.error.classList.remove("success");
    if (!email) {
      elements.error.textContent = "Informe seu e-mail para receber a recuperação de senha.";
      return;
    }
    try {
      await authModule.sendPasswordResetEmail(auth, email);
      elements.error.textContent = "E-mail de recuperação enviado. Confira também a caixa de spam.";
      elements.error.classList.add("success");
    } catch (error) {
      elements.error.textContent = error.code === "auth/too-many-requests"
        ? "Muitas solicitações. Aguarde alguns minutos."
        : "Não foi possível enviar a recuperação de senha.";
    }
  });

  elements.logout.addEventListener("click", () => authModule.signOut(auth));

  elements.inviteForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    elements.inviteError.textContent = "";
    elements.inviteCode.classList.add("hidden");
    try {
      const user = auth.currentUser;
      if (!user) throw new Error("Usuário não autenticado.");
      const randomData = crypto.getRandomValues(new Uint8Array(18));
      const inviteCode = Array.from(randomData, (byte) =>
        String.fromCharCode(byte)
      ).join("");
      const encodedCode = btoa(inviteCode)
        .replaceAll("+", "-")
        .replaceAll("/", "_")
        .replaceAll("=", "");
      const digest = await crypto.subtle.digest(
        "SHA-256",
        new TextEncoder().encode(encodedCode)
      );
      const inviteId = Array.from(new Uint8Array(digest), (byte) =>
        byte.toString(16).padStart(2, "0")
      ).join("");
      await firestoreModule.setDoc(firestoreModule.doc(db, "deviceInvites", inviteId), {
        responsibleUid: user.uid,
        deviceName: document.querySelector("#deviceName").value.trim().slice(0, 60),
        createdAt: firestoreModule.serverTimestamp(),
        expiresAt: firestoreModule.Timestamp.fromMillis(Date.now() + 9 * 60 * 1000),
        claimed: false
      });
      elements.inviteCode.textContent = encodedCode;
      elements.inviteCode.classList.remove("hidden");
    } catch {
      elements.inviteError.textContent = "Não foi possível gerar o convite.";
    }
  });
}

startFirebase().catch((error) => {
  console.error("Firebase não foi iniciado.", error);
});
