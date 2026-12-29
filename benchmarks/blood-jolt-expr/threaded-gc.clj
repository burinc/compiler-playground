(def workers 4)
(def mode (first *command-line-args*))
(def rps? (= mode "rps"))
(def periodic? (= mode "periodic"))
(def requests (if rps? 8192 1024))

(defn request [seed]
  ;; Same reference-array shape as the single-threaded GC case.
  (let [rows (mapv (fn [i] (object-array (repeat 16 [(+ seed i)]))) (range 64))]
    (+ (count rows) (first (aget (peek rows) 15)))))

;; Only Blood resolves the arena API. Both runtimes run the same request body.
(def run-request (if (= "arena" (second *command-line-args*))
                   (eval '(fn [seed] (jolt.arena/call-with-arena request seed)))
                   request))

(defn serve [ready start worker-id]
  (let [live (mapv (fn [i] (object-array (repeat 16 [i]))) (range 4096))]
    (dotimes [i 64] (run-request i))
    (deliver ready true)
    @start
    (if rps?
      (loop [i 0 sum 0]
        (if (< i requests)
          (recur (inc i) (+ sum (run-request i)))
          [(+ sum (first (aget (peek live) 15))) nil]))
      (loop [i 0 sum 0 samples []]
        (if (< i requests)
          (let [t (System/nanoTime)
                answer (run-request i)
                ;; Stagger explicit collections across workers.
                _ (when (and periodic? (= (mod (+ i (* worker-id 8)) 32) 31)) (System/gc))
                elapsed (- (System/nanoTime) t)]
            (recur (inc i) (+ sum answer) (conj samples elapsed)))
          [(+ sum (first (aget (peek live) 15))) samples])))))

(let [start (promise)
      ready (mapv (fn [_] (promise)) (range workers))
      jobs (mapv (fn [id] (future (serve (nth ready id) start id))) (range workers))]
  (doseq [r ready] @r)
  (let [t (System/nanoTime)
        _ (deliver start true)
        results (mapv deref jobs)
        _ (when-not rps? (System/gc))
        elapsed (- (System/nanoTime) t)]
    (let [expected (+ (* requests 127) (quot (* requests (dec requests)) 2) 4095)
          total (* workers requests)]
      (doseq [[answer times] results]
        (when-not (and (= answer expected) (= (count times) (if rps? 0 requests)))
          (throw (Exception. "Incomplete request batch or checksum mismatch"))))
      (println "RESULT" (/ (* total 1e9) elapsed)
               (if rps? 0.0 (/ (nth (sort (mapcat second results))
                                     (dec (quot (+ (* total 99) 99) 100))) 1e6))))))
(shutdown-agents)
