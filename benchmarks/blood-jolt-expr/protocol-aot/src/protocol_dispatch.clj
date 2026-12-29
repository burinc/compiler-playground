(ns protocol-dispatch)

;; Same monomorphic call site as the warm suite's "protocol dispatch 500k".
(defprotocol Valued (pval [this dx]))
(defrecord Point [x y]
  Valued
  (pval [this dx] (+ (:x this) (:y this) dx)))
(def pt (->Point 13 29))

(defn proto-loop [n]
  (loop [i 0 acc 0]
    (if (< i n) (recur (inc i) (+ acc (pval pt i))) acc)))

(defn -main [& _]
  (dotimes [_ 2] (proto-loop 500000))
  (dotimes [_ 5]
    (let [start (System/nanoTime)
          answer (proto-loop 500000)
          elapsed (- (System/nanoTime) start)]
      (println "SAMPLE" elapsed answer))))
