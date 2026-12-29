(ns kernels
  (:gen-class))

(def MOD 1000000007)

;; 1. Scalar loop/recur arithmetic
(defn sum-squares [n]
  (loop [i 0 acc 0]
    (if (< i n)
      (recur (inc i) (mod (+ acc (* i i)) MOD))
      acc)))

;; 2. Recursive fib
(defn fib [n]
  (if (< n 2) n (+ (fib (- n 1)) (fib (- n 2)))))

;; 3. Recursive tak
(defn tak [x y z]
  (if (< y x)
    (tak (tak (- x 1) y z)
         (tak (- y 1) z x)
         (tak (- z 1) x y))
    z))

;; 4. Protocol + defrecord dispatch (same shape as protocol-aot)
(defprotocol Valued (pval [this dx]))
(defrecord Point [x y]
  Valued
  (pval [this dx] (+ (:x this) (:y this) dx)))
(def pt (->Point 13 29))

(defn proto-loop [n]
  (loop [i 0 acc 0]
    (if (< i n) (recur (inc i) (+ acc (pval pt i))) acc)))

;; 5. Record field access
(defn rec-field-loop [n]
  (loop [i 0 acc 0]
    (if (< i n) (recur (inc i) (+ acc (.-x pt) (.-y pt))) acc)))

;; 6. double-array luma/gamma kernel modeled on splat-painter
(defn fill-double-inputs [^doubles src n]
  (loop [i 0]
    (when (< i n)
      (aset src i (+ 0.1 (* 0.0001 (double i))))
      (recur (inc i)))))

(defn double-gamma-kernel [^doubles src ^doubles dst n]
  (loop [i 0 acc 0.0]
    (if (< i n)
      (let [x (aget src i)
            y (Math/sqrt (Math/pow (+ x 0.25) 1.8))]
        (aset dst i y)
        (recur (inc i) (+ acc y)))
      acc)))

;; 7. float-array + Math/pow + 3-elem RGB vector/closure kernel modeled on almaz
(defn fill-float-rgb [^floats rgb n]
  (loop [i 0]
    (when (< i n)
      (let [base (* 3 i)
            t (/ (double i) (double n))]
        (aset rgb base (float (+ 0.05 (* 0.9 t))))
        (aset rgb (+ base 1) (float (+ 0.1 (* 0.8 (- 1.0 t)))))
        (aset rgb (+ base 2) (float (+ 0.15 (* 0.7 t))))
        (recur (inc i))))))

(defn float-rgb-transform [^floats src ^floats dst n]
  (let [f (fn [v]
            (let [r (nth v 0)
                  g (nth v 1)
                  b (nth v 2)]
              [(Math/pow (+ (double r) 0.01) 0.45)
               (Math/pow (+ (double g) 0.01) 0.45)
               (Math/pow (+ (double b) 0.01) 0.45)]))]
    (loop [i 0 acc 0.0]
      (if (< i n)
        (let [base (* 3 i)
              out (f [(aget src base) (aget src (+ base 1)) (aget src (+ base 2))])
              r2 (nth out 0)
              g2 (nth out 1)
              b2 (nth out 2)]
          (aset dst base (float r2))
          (aset dst (+ base 1) (float g2))
          (aset dst (+ base 2) (float b2))
          (recur (inc i) (+ acc r2 g2 b2)))
        acc))))

(defn bench-case [label warmups runs f fmt-fn]
  (dotimes [_ warmups] (f))
  (let [samples (loop [k 0 out []]
                  (if (< k runs)
                    (let [t0 (System/nanoTime)
                          v (f)
                          dt (- (System/nanoTime) t0)]
                      (recur (inc k) (conj out [dt v])))
                    out))
        times (sort (map first samples))
        med (nth times (quot (count times) 2))
        last-v (second (last samples))]
    (println (str "OPTBENCH|" label "|" med "|" (first times) "|" (fmt-fn last-v)))))

(defn round-int [x] (long (Math/floor (+ (* x 1000.0) 0.5))))

(defn -main [& _]
  (let [d-n 65536
        d-src (double-array d-n)
        d-dst (double-array d-n)
        f-n 32768
        f-src (float-array (* 3 f-n))
        f-dst (float-array (* 3 f-n))]
    (fill-double-inputs d-src d-n)
    (fill-float-rgb f-src f-n)
    (bench-case "sum-squares 500k" 2 5 #(sum-squares 500000) str)
    (bench-case "fib 32" 2 5 #(fib 32) str)
    (bench-case "tak 24 16 8" 2 5 #(tak 24 16 8) str)
    (bench-case "protocol dispatch 500k" 2 5 #(proto-loop 500000) str)
    (bench-case "record field 500k" 2 5 #(rec-field-loop 500000) str)
    (bench-case "double-array gamma 64k" 2 5 #(double-gamma-kernel d-src d-dst d-n) #(str (round-int %)))
    (bench-case "float-array rgb-pow 32k" 2 5 #(float-rgb-transform f-src f-dst f-n) #(str (round-int %)))))
