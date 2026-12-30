(ns app.futures)

;; All eight workers must start before any of them can finish. A serial
;; fallback would produce the same checksum on an ungated workload.
(defn- bands [offset]
  (let [a (double-array 16384)
        ready (atom 0)
        start (promise)
        workers (mapv (fn [band]
                        (future
                          (when (= 8 (swap! ready inc)) (deliver start true))
                          @start
                          (dotimes [i 2048]
                            (aset a (+ (* band 2048) i) (double (+ offset band))))))
                      (range 8))]
    (run! deref workers)
    (long (reduce + a))))

(defn -main [& _]
  (try
    (println (bands 0))
    (let [parents (mapv (fn [offset] (future (bands offset))) [1 2])]
      (prn (mapv deref parents)))
    (finally (shutdown-agents))))
