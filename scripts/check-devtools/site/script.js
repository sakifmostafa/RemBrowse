function add(a, b) {
  const sum = a + b;
  return sum;
}

function onRun() {
  const answer = add(2, 3);
  document.getElementById("sum").textContent = `2 + 3 = ${answer}`;
}

document.addEventListener("DOMContentLoaded", () => {
  document.getElementById("run").addEventListener("click", onRun);
  const shadow = document.getElementById("host").attachShadow({ mode: "closed" });
  shadow.innerHTML = '<p id="inner">In a shadow tree</p>';
  const far = location.hostname == "localhost" ? "127.0.0.1" : "localhost";
  document.getElementById("far").src = `http://${far}:${location.port}/frame.html?far`;
  document.getElementById("list").append(
    ...Array.from({ length: 60 }, (_, i) =>
      Object.assign(document.createElement("li"), { textContent: `Row ${i}` })
    )
  );
  localStorage.setItem("colour", "green");
  document.cookie = "cookie=chocolate";
  console.log("The page says hello", { answer: 42 });
  fetch("data?first=1").then(response => response.json());
});

if (isSecureContext && navigator.serviceWorker) {
  navigator.serviceWorker.register("worker.js").catch(() => {});
}
