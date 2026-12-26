// The pet at the top of the page. Feed, Play and Clean show the same painted moves as the widget.
(function () {
  var PETS = {
    cat: { name: "Miu", bowl: false, feed: "Miu tucks in.", play: "Miu is off after a butterfly.", clean: "Miu shakes off the water." },
    dog: { name: "Bo", bowl: false, feed: "Bo tucks in.", play: "Bo is off after a butterfly.", clean: "Bo shakes off the water." },
    marimo: { name: "Momo", bowl: true, feed: "Momo soaks up the sun.", play: "Momo rolls about.", clean: "Momo has a good squeeze." },
    fish: { name: "Goldie", bowl: true, feed: "Goldie catches a flake.", play: "Goldie goes for a swim.", clean: "Goldie wriggles clean." }
  };
  var CARE = ["feed", "play", "clean"];
  var START = { feed: 0.45, play: 0.7, clean: 0.6 };
  var still = window.matchMedia("(prefers-reduced-motion: reduce)");
  var pet = document.getElementById("pet");
  var sprite = pet.querySelector(".sprite");
  var said = document.getElementById("said");
  var now = "cat";
  var timer;

  function rest() {
    clearInterval(timer);
    sprite.classList.remove("moving");
  }

  function ring(care, full) {
    // The ring is drawn with pathLength 100.
    document.querySelector("[data-care=" + care + "] .full").style.strokeDashoffset = 100 - full * 100;
  }

  function move(care) {
    rest();
    var frame = 0, frames = 12;
    // Without motion, one picture of the move for a moment.
    var only = still.matches ? 3 : null;
    sprite.style.setProperty("--row", CARE.indexOf(care));
    sprite.style.setProperty("--col", only === null ? 0 : only);
    sprite.classList.add("moving");
    timer = setInterval(function () {
      frame++;
      if (frame >= frames) return rest();
      if (only === null) sprite.style.setProperty("--col", frame % 6);
    }, 190);
  }

  function show(id) {
    now = id;
    rest();
    pet.classList.toggle("bowl", PETS[id].bowl);
    pet.setAttribute("aria-label", "Stroke " + PETS[id].name);
    sprite.style.setProperty("--still", "url(assets/" + id + ".webp)");
    sprite.style.setProperty("--moves", "url(assets/" + id + "-moves.webp)");
    new Image().src = "assets/" + id + "-moves.webp";
    said.textContent = "This is " + PETS[id].name + ". Try the buttons.";
    CARE.forEach(function (c) { ring(c, START[c]); });
  }

  document.querySelectorAll("[data-care]").forEach(function (b) {
    b.addEventListener("click", function () {
      var care = b.dataset.care;
      move(care);
      ring(care, 1);
      said.textContent = PETS[now][care];
    });
  });
  document.querySelectorAll("input[name=pet]").forEach(function (r) {
    r.addEventListener("change", function () { show(r.value); });
    if (r.checked) now = r.value;
  });
  pet.addEventListener("click", function () { said.textContent = PETS[now].name + ": How are you today?"; });
  show(now);
})();
